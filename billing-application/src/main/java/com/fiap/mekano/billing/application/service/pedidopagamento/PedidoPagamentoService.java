package com.fiap.mekano.billing.application.service.pedidopagamento;

import com.fiap.mekano.billing.application.service.pagamento.PagamentoEfeitos;
import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.event.PedidoPagamentoCriadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.MercadoPagoException;
import com.fiap.mekano.billing.domain.gateway.CriarPedidoQrCommand;
import com.fiap.mekano.billing.domain.gateway.PedidoMercadoPago;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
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
    private final PagamentoRepositoryPort pagamentoRepository;
    private final MercadoPagoGatewayPort gateway;
    private final PagamentoEfeitos efeitos;
    private final Event<PedidoPagamentoCriadoEvent> pedidoCriadoEvent;

    @Inject
    PedidoPagamentoService self;

    @Inject
    public PedidoPagamentoService(OrcamentoRepositoryPort orcamentoRepository,
                                  PedidoPagamentoRepositoryPort pedidoRepository,
                                  PagamentoRepositoryPort pagamentoRepository,
                                  MercadoPagoGatewayPort gateway,
                                  PagamentoEfeitos efeitos,
                                  Event<PedidoPagamentoCriadoEvent> pedidoCriadoEvent) {
        this.orcamentoRepository = orcamentoRepository;
        this.pedidoRepository = pedidoRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.gateway = gateway;
        this.efeitos = efeitos;
        this.pedidoCriadoEvent = pedidoCriadoEvent;
    }

    /**
     * Ingresso idempotente para criação do pedido de pagamento do Mercado Pago, usado pelo endpoint REST
     * e pela cobrança automática ao consumir {@code OSFinalizada}. Um novo pedido só nasce quando o
     * anterior expirou, foi cancelado ou estornado (RN-025).
     */
    @Transactional
    public ResultadoCriacaoPedido criar(UUID ordemServicoUuid, UUID orcamentoUuid) {
        Orcamento orcamento = resolverOrcamento(ordemServicoUuid, orcamentoUuid);
        Log.infof("Criando pedido de pagamento Mercado Pago: orcamentoUuid=%s, ordemServicoUuid=%s",
                orcamento.getUuid(), orcamento.getOrdemServicoUuid());

        var existente = pedidoRepository.findByOrcamentoUuid(orcamento.getUuid());
        if (existente.isPresent() && !permiteNovoPedido(existente.get())) {
            PedidoPagamento pedido = existente.get();
            Log.infof("Criação de pedido em replay (idempotente): pedidoUuid=%s, status=%s",
                    pedido.getUuid(), pedido.getStatus());
            if (pedido.getStatus().permiteRetentativa()) {
                pedidoCriadoEvent.fire(new PedidoPagamentoCriadoEvent(pedido.getUuid()));
            }
            return new ResultadoCriacaoPedido(pedido, false);
        }
        exigirSemPagamentoManualValido(orcamento.getUuid());

        PedidoPagamento pedido = PedidoPagamento.criar(
                orcamento.getUuid(),
                orcamento.getOrdemServicoUuid(),
                orcamento.getValorTotal(),
                orcamento.getDescricao());
        PedidoPagamento salvo = pedidoRepository.save(pedido);
        pedidoCriadoEvent.fire(new PedidoPagamentoCriadoEvent(salvo.getUuid()));
        return new ResultadoCriacaoPedido(salvo, true);
    }

    private boolean permiteNovoPedido(PedidoPagamento pedido) {
        StatusPedidoPagamento status = pedido.getStatus();
        return status == StatusPedidoPagamento.EXPIRADO || status == StatusPedidoPagamento.CANCELADO
                || status == StatusPedidoPagamento.ESTORNADO;
    }

    /** ERR-058: pagamento duplicado é recusado (RN-023). */
    private void exigirSemPagamentoManualValido(UUID orcamentoUuid) {
        boolean pagoManual = pagamentoRepository.findByOrcamentoUuid(orcamentoUuid)
                .map(pagamento -> pagamento.getStatus() == StatusPagamento.CONFIRMADO)
                .orElse(false);
        if (pagoManual) {
            throw new DomainException(409, "já existe pagamento válido para este orçamento");
        }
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
        // PAGO continua sincronizável: o estorno feito direto no Mercado Pago só chega por aqui (RN-004).
        if (pedido.getStatus().estaFinalizado() && pedido.getStatus() != StatusPedidoPagamento.PAGO) {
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
        confirmarPedido(pedido, "simulated");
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
            throw new DomainException(400, "ordemServicoUuid é obrigatório para listar pedidos de pagamento");
        }
        return pedidoRepository.findByOrdemServicoUuid(ordemServicoUuid);
    }

    private PedidoPagamento aplicarRespostaGateway(PedidoPagamento pedido, PedidoMercadoPago resposta) {
        String statusGateway = resposta.status() == null ? "" : resposta.status().toLowerCase(Locale.ROOT);
        if (pedido.getStatus() == StatusPedidoPagamento.PAGO && !"refunded".equals(statusGateway)) {
            // Pedido já pago: só o estorno altera o estado; "processed"/"paid" são reenvios idempotentes.
            Log.infof("Resposta do gateway ignorada para pedido pago: pedidoUuid=%s, statusGateway=%s",
                    pedido.getUuid(), statusGateway);
            return pedido;
        }
        switch (statusGateway) {
            case "processed", "paid" -> {
                pedido.atualizarStatusGateway(resposta.statusDetail());
                confirmarPedido(pedido, resposta.statusDetail());
            }
            case "canceled", "cancelled" -> {
                pedido.atualizarStatusGateway(resposta.statusDetail());
                pedido.marcarCancelado();
                pedidoRepository.save(pedido);
            }
            case "failed", "rejected", "refused" -> {
                // Recusado: nenhum status novo; o pedido é cancelado, a entrega segue bloqueada, a recepção
                // é avisada e um novo pedido pode ser gerado (RN-024, RN-025; interpretação).
                pedido.atualizarStatusGateway(resposta.statusDetail());
                pedido.marcarCancelado();
                pedidoRepository.save(pedido);
                efeitos.recusadoOuExpirado(pedido.getUuid(), pedido.getOrdemServicoUuid(), "RECUSADO");
            }
            case "expired" -> {
                pedido.atualizarStatusGateway(resposta.statusDetail());
                pedido.marcarExpirado();
                pedidoRepository.save(pedido);
                efeitos.recusadoOuExpirado(pedido.getUuid(), pedido.getOrdemServicoUuid(), "EXPIRADO");
            }
            case "refunded" -> registrarEstornoDoGateway(pedido, resposta);
            default -> {
                pedido.marcarAguardandoPagamento(
                        resposta.orderId(), resposta.qrData(), resposta.statusDetail());
                pedidoRepository.save(pedido);
            }
        }
        return pedido;
    }

    /**
     * Estorno informado pelo gateway (RN-004): pedido PAGO vira ESTORNADO e emite {@code PagamentoEstornado}
     * uma única vez. Pedido que não estava pago é ignorado com log, sem erro nem rollback, para que webhook e
     * sincronização nunca respondam 422 por isso. Reenvio com o pedido já estornado não é sincronizado.
     */
    private void registrarEstornoDoGateway(PedidoPagamento pedido, PedidoMercadoPago resposta) {
        if (pedido.getStatus() != StatusPedidoPagamento.PAGO) {
            Log.warnf("Estorno informado pelo gateway ignorado: pedido não estava pago. pedidoUuid=%s, status=%s",
                    pedido.getUuid(), pedido.getStatus());
            return;
        }
        pedido.atualizarStatusGateway(resposta.statusDetail());
        pedido.marcarEstornado();
        pedidoRepository.save(pedido);
        efeitos.estornado(pedido.getOrcamentoUuid(), pedido.getOrdemServicoUuid(), pedido.getUuid(),
                pedido.getValor());
    }

    /**
     * Confirma o pagamento do pedido. Se o orçamento já tem pagamento manual válido, este pagamento é o
     * excedente: é estornado no gateway e não gera {@code PagamentoConfirmado} (RN-023).
     */
    private void confirmarPedido(PedidoPagamento pedido, String statusDetail) {
        PagamentoConfirmadoEvent evento = pedido.confirmarPagamento(statusDetail);
        if (evento == null) {
            pedidoRepository.save(pedido);
            return;
        }
        boolean jaPagoManualmente = pagamentoRepository.findByOrcamentoUuid(pedido.getOrcamentoUuid())
                .map(pagamento -> pagamento.getStatus() == StatusPagamento.CONFIRMADO)
                .orElse(false);
        if (jaPagoManualmente) {
            Log.warnf("Pagamento duplicado estornado: pedidoUuid=%s, orcamentoUuid=%s",
                    pedido.getUuid(), pedido.getOrcamentoUuid());
            gateway.estornarPedido(pedido.getMercadoPagoOrderId());
            pedido.marcarEstornado();
            pedidoRepository.save(pedido);
            return;
        }
        pedidoRepository.save(pedido);
        efeitos.confirmado(pedido.getOrcamentoUuid(), pedido.getOrdemServicoUuid(), pedido.getUuid(),
                pedido.getValor(), evento.confirmadoEm());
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
            throw new DomainException(400, "ordemServicoUuid ou orcamentoUuid é obrigatório");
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
            throw new DomainException(409, "orçamento não está vinculado a uma ordem de serviço");
        }
        if (ordemServicoSolicitada != null
                && !ordemServicoSolicitada.equals(orcamento.getOrdemServicoUuid())) {
            throw new DomainException(409, "orçamento não pertence à ordem de serviço informada");
        }
    }
}
