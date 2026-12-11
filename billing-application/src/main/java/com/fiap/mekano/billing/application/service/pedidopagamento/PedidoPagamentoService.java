package com.fiap.mekano.billing.application.service.pedidopagamento;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.event.PedidoPagamentoCriadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.MercadoPagoException;
import com.fiap.mekano.billing.domain.gateway.CriarPedidoQrCommand;
import com.fiap.mekano.billing.domain.gateway.PedidoMercadoPago;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoConfirmadoOutboxPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@ApplicationScoped
public class PedidoPagamentoService {

    private final OrcamentoRepositoryPort orcamentoRepository;
    private final PedidoPagamentoRepositoryPort pedidoRepository;
    private final MercadoPagoGatewayPort gateway;
    private final PagamentoConfirmadoOutboxPort outboxPort;
    private final Event<PedidoPagamentoCriadoEvent> pedidoCriadoEvent;

    @Inject
    PedidoPagamentoService self;

    @Inject
    public PedidoPagamentoService(OrcamentoRepositoryPort orcamentoRepository,
                                  PedidoPagamentoRepositoryPort pedidoRepository,
                                  MercadoPagoGatewayPort gateway,
                                  PagamentoConfirmadoOutboxPort outboxPort,
                                  Event<PedidoPagamentoCriadoEvent> pedidoCriadoEvent) {
        this.orcamentoRepository = orcamentoRepository;
        this.pedidoRepository = pedidoRepository;
        this.gateway = gateway;
        this.outboxPort = outboxPort;
        this.pedidoCriadoEvent = pedidoCriadoEvent;
    }

    /**
     * Ingresso idempotente para criação do pedido de pagamento do Mercado Pago.
     * Pode ser chamado pelo endpoint REST de teste hoje e pelo consumidor do broker no futuro.
     */
    @Transactional
    public ResultadoCriacaoPedido criar(UUID ordemServicoUuid, UUID orcamentoUuid) {
        Orcamento orcamento = resolverOrcamento(ordemServicoUuid, orcamentoUuid);
        Log.infof("Criando pedido de pagamento Mercado Pago: orcamentoUuid=%s, ordemServicoUuid=%s",
                orcamento.getUuid(), orcamento.getOrdemServicoUuid());

        var existente = pedidoRepository.findByOrcamentoUuid(orcamento.getUuid());
        if (existente.isPresent()) {
            PedidoPagamento pedido = existente.get();
            Log.infof("Criação de pedido em replay (idempotente): pedidoUuid=%s, status=%s",
                    pedido.getUuid(), pedido.getStatus());
            if (pedido.getStatus().permiteRetentativa()) {
                pedidoCriadoEvent.fire(new PedidoPagamentoCriadoEvent(pedido.getUuid()));
            }
            return new ResultadoCriacaoPedido(pedido, false);
        }

        PedidoPagamento pedido = PedidoPagamento.criar(
                orcamento.getUuid(),
                orcamento.getOrdemServicoUuid(),
                orcamento.getValorTotal(),
                orcamento.getDescricao());
        PedidoPagamento salvo = pedidoRepository.save(pedido);
        pedidoCriadoEvent.fire(new PedidoPagamentoCriadoEvent(salvo.getUuid()));
        return new ResultadoCriacaoPedido(salvo, true);
    }

    /**
     * Executa a chamada ao Mercado Pago após o commit do pedido local.
     */
    void aoCriarPedido(@Observes(during = TransactionPhase.AFTER_SUCCESS) PedidoPagamentoCriadoEvent evento) {
        Log.infof("Processando pedido de pagamento após commit: pedidoUuid=%s", evento.pedidoPagamentoUuid());
        try {
            self.processar(evento.pedidoPagamentoUuid());
        } catch (RuntimeException exception) {
            Log.errorf(exception, "Falha ao processar pedido de pagamento: pedidoUuid=%s",
                    evento.pedidoPagamentoUuid());
        }
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public PedidoPagamento processar(UUID pedidoUuid) {
        PedidoPagamento pedido = buscarParaAtualizacao(pedidoUuid);
        if (!pedido.getStatus().permiteRetentativa()) {
            Log.infof("Pedido de pagamento não está em estado processável: pedidoUuid=%s, status=%s",
                    pedidoUuid, pedido.getStatus());
            return pedido;
        }
        try {
            PedidoMercadoPago resposta = gateway.criarPedidoQr(new CriarPedidoQrCommand(
                    pedido.getValor(),
                    pedido.getDescricao(),
                    pedido.getExternalReference(),
                    pedido.getIdempotencyKey(),
                    pedido.getExpiraEm()));
            pedido.marcarAguardandoPagamento(resposta.orderId(), resposta.qrData(), resposta.statusDetail());
            Log.infof("Pedido aguardando pagamento: pedidoUuid=%s, mercadoPagoOrderId=%s",
                    pedidoUuid, resposta.orderId());
        } catch (MercadoPagoException exception) {
            Log.errorf("Falha no gateway ao criar pedido: pedidoUuid=%s, detalhe=%s",
                    pedidoUuid, exception.getMessage());
            pedido.marcarFalha(exception.getMessage());
        }
        return pedidoRepository.save(pedido);
    }

    public PedidoPagamento tentarNovamente(UUID pedidoUuid) {
        PedidoPagamento pedido = buscar(pedidoUuid);
        if (!pedido.getStatus().permiteRetentativa()) {
            throw new DomainException(409, "pedido de pagamento não permite nova tentativa no status "
                    + pedido.getStatus());
        }
        return self.processar(pedidoUuid);
    }

    @Transactional
    public PedidoPagamento sincronizar(UUID pedidoUuid) {
        PedidoPagamento pedido = buscarParaAtualizacao(pedidoUuid);
        if (pedido.getStatus().estaFinalizado()) {
            Log.infof("Sincronização ignorada para pedido finalizado: pedidoUuid=%s, status=%s",
                    pedidoUuid, pedido.getStatus());
            return pedido;
        }
        if (pedido.getMercadoPagoOrderId() == null) {
            throw new DomainException(409, "pedido de pagamento ainda não possui identificador no Mercado Pago");
        }
        PedidoMercadoPago resposta = gateway.consultarPedido(pedido.getMercadoPagoOrderId());
        PedidoPagamento atualizado = aplicarRespostaGateway(pedido, resposta);
        Log.infof("Pedido sincronizado: pedidoUuid=%s, statusGateway=%s, status=%s",
                pedidoUuid, resposta.status(), atualizado.getStatus());
        return atualizado;
    }

    @Transactional
    public PedidoPagamento cancelar(UUID pedidoUuid) {
        PedidoPagamento pedido = buscarParaAtualizacao(pedidoUuid);
        if (pedido.getStatus() == StatusPedidoPagamento.CANCELADO) {
            return pedido;
        }
        if (pedido.getStatus().estaFinalizado()) {
            throw new DomainException(409, "pedido de pagamento já está finalizado com status "
                    + pedido.getStatus());
        }
        if (pedido.getMercadoPagoOrderId() != null) {
            gateway.cancelarPedido(pedido.getMercadoPagoOrderId());
        }
        pedido.marcarCancelado();
        return pedidoRepository.save(pedido);
    }

    @Transactional
    public PedidoPagamento simularPagamento(UUID pedidoUuid) {
        if (!gateway.permiteSimulacao()) {
            throw new DomainException(403, "simulação de pagamento não permitida no ambiente atual");
        }
        PedidoPagamento pedido = buscarParaAtualizacao(pedidoUuid);
        if (pedido.getStatus() == StatusPedidoPagamento.PAGO) {
            return pedido;
        }
        if (pedido.getStatus() != StatusPedidoPagamento.AGUARDANDO_PAGAMENTO
                && !pedido.getStatus().permiteRetentativa()) {
            throw new DomainException(409, "estado do pedido não permite simulação de pagamento: "
                    + pedido.getStatus());
        }
        if (pedido.getMercadoPagoOrderId() == null) {
            pedido.marcarAguardandoPagamento("SIMULADO-" + pedido.getUuid(), "SIMULACAO", "simulated");
        }
        PagamentoConfirmadoEvent evento = pedido.confirmarPagamento("simulated");
        pedidoRepository.save(pedido);
        if (evento != null) {
            outboxPort.registrar(evento);
        }
        Log.infof("Pagamento simulado com sucesso: pedidoUuid=%s", pedidoUuid);
        return pedido;
    }

    public PedidoPagamento buscar(UUID pedidoUuid) {
        return pedidoRepository.findByUuid(pedidoUuid)
                .orElseThrow(() -> {
                    Log.warnf("Pedido de pagamento não encontrado: pedidoUuid=%s", pedidoUuid);
                    return new DomainException(404, "pedido de pagamento não encontrado: " + pedidoUuid);
                });
    }

    public List<PedidoPagamento> listarPorOrdemServico(UUID ordemServicoUuid) {
        if (ordemServicoUuid == null) {
            throw new DomainException(422, "ordemServicoUuid é obrigatório para listar pedidos de pagamento");
        }
        return pedidoRepository.findByOrdemServicoUuid(ordemServicoUuid);
    }

    private PedidoPagamento aplicarRespostaGateway(PedidoPagamento pedido, PedidoMercadoPago resposta) {
        String statusGateway = resposta.status() == null ? "" : resposta.status().toLowerCase(Locale.ROOT);
        switch (statusGateway) {
            case "processed", "paid" -> {
                pedido.atualizarStatusGateway(resposta.statusDetail());
                PagamentoConfirmadoEvent evento = pedido.confirmarPagamento(resposta.statusDetail());
                pedidoRepository.save(pedido);
                if (evento != null) {
                    outboxPort.registrar(evento);
                }
            }
            case "canceled", "cancelled" -> {
                pedido.atualizarStatusGateway(resposta.statusDetail());
                pedido.marcarCancelado();
                pedidoRepository.save(pedido);
            }
            case "expired" -> {
                pedido.atualizarStatusGateway(resposta.statusDetail());
                pedido.marcarExpirado();
                pedidoRepository.save(pedido);
            }
            case "refunded" -> {
                pedido.atualizarStatusGateway(resposta.statusDetail());
                pedido.marcarEstornado();
                pedidoRepository.save(pedido);
            }
            default -> {
                pedido.marcarAguardandoPagamento(
                        resposta.orderId(), resposta.qrData(), resposta.statusDetail());
                pedidoRepository.save(pedido);
            }
        }
        return pedido;
    }

    private PedidoPagamento buscarParaAtualizacao(UUID pedidoUuid) {
        return pedidoRepository.findByUuidForUpdate(pedidoUuid)
                .orElseThrow(() -> {
                    Log.warnf("Pedido de pagamento não encontrado: pedidoUuid=%s", pedidoUuid);
                    return new DomainException(404, "pedido de pagamento não encontrado: " + pedidoUuid);
                });
    }

    private Orcamento resolverOrcamento(UUID ordemServicoUuid, UUID orcamentoUuid) {
        if (ordemServicoUuid == null && orcamentoUuid == null) {
            throw new DomainException(422, "ordemServicoUuid ou orcamentoUuid é obrigatório");
        }
        if (orcamentoUuid != null) {
            Orcamento orcamento = orcamentoRepository.findByUuidForUpdate(orcamentoUuid)
                    .orElseThrow(() -> {
                        Log.warnf("Orçamento não encontrado para pedido de pagamento: orcamentoUuid=%s",
                                orcamentoUuid);
                        return new DomainException(404, "orçamento não encontrado: " + orcamentoUuid);
                    });
            validarOrcamento(orcamento, ordemServicoUuid);
            return orcamento;
        }

        List<Orcamento> aprovados = orcamentoRepository.findByOrdemServicoUuid(ordemServicoUuid).stream()
                .filter(orcamento -> orcamento.getStatus() == StatusOrcamento.APROVADO)
                .toList();
        if (aprovados.isEmpty()) {
            throw new DomainException(404, "nenhum orçamento aprovado encontrado para a ordem de serviço "
                    + ordemServicoUuid);
        }
        if (aprovados.size() > 1) {
            throw new DomainException(409, "mais de um orçamento aprovado para a ordem de serviço "
                    + ordemServicoUuid + "; informe orcamentoUuid");
        }
        UUID uuidSelecionado = aprovados.get(0).getUuid();
        return orcamentoRepository.findByUuidForUpdate(uuidSelecionado)
                .orElseThrow(() -> new DomainException(404, "orçamento não encontrado: " + uuidSelecionado));
    }

    private void validarOrcamento(Orcamento orcamento, UUID ordemServicoSolicitada) {
        if (orcamento.getStatus() != StatusOrcamento.APROVADO) {
            throw new DomainException(409, "pedido de pagamento só pode ser criado para orçamento aprovado");
        }
        if (orcamento.getOrdemServicoUuid() == null) {
            throw new DomainException(422, "orçamento não está vinculado a uma ordem de serviço");
        }
        if (ordemServicoSolicitada != null
                && !ordemServicoSolicitada.equals(orcamento.getOrdemServicoUuid())) {
            throw new DomainException(409, "orçamento não pertence à ordem de serviço informada");
        }
    }
}
