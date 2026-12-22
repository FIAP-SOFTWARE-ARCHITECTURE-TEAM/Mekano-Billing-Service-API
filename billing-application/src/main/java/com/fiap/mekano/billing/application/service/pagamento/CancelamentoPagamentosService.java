package com.fiap.mekano.billing.application.service.pagamento;

import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Objects;
import java.util.UUID;

/**
 * Cancelamento e estorno de cobranças: ao consumir {@code OSCancelada} (RN-004) e ao devolver o adendo a
 * pendente por recusa de reserva (RN-043). Sempre dentro da transação do chamador.
 */
@ApplicationScoped
public class CancelamentoPagamentosService {

    private final OrcamentoRepositoryPort orcamentoRepository;
    private final PedidoPagamentoRepositoryPort pedidoRepository;
    private final PagamentoRepositoryPort pagamentoRepository;
    private final MercadoPagoGatewayPort gateway;
    private final PagamentoEfeitos efeitos;
    private final AlertaFalhaPort alerta;

    @Inject
    public CancelamentoPagamentosService(OrcamentoRepositoryPort orcamentoRepository,
                                         PedidoPagamentoRepositoryPort pedidoRepository,
                                         PagamentoRepositoryPort pagamentoRepository,
                                         MercadoPagoGatewayPort gateway, PagamentoEfeitos efeitos,
                                         AlertaFalhaPort alerta) {
        this.orcamentoRepository = orcamentoRepository;
        this.pedidoRepository = pedidoRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.gateway = gateway;
        this.efeitos = efeitos;
        this.alerta = alerta;
    }

    /** Cancela o pedido e o pagamento manual do orçamento que ainda não foram pagos. */
    public void cancelarNaoPagos(UUID orcamentoUuid) {
        pedidoRepository.findByOrcamentoUuid(orcamentoUuid)
                .filter(pedido -> pedido.getStatus().permiteRetentativa()
                        || pedido.getStatus() == StatusPedidoPagamento.AGUARDANDO_PAGAMENTO)
                .ifPresent(pedido -> {
                    if (pedido.getMercadoPagoOrderId() != null) {
                        gateway.cancelarPedido(pedido.getMercadoPagoOrderId());
                    }
                    pedido.marcarCancelado();
                    pedidoRepository.save(pedido);
                    Log.infof("Pedido de pagamento cancelado: pedidoUuid=%s", pedido.getUuid());
                });
        pagamentoRepository.findByOrcamentoUuid(orcamentoUuid)
                .filter(pagamento -> pagamento.getStatus() == StatusPagamento.AGUARDANDO_PAGAMENTO)
                .ifPresent(pagamento -> {
                    pagamento.cancelar();
                    pagamentoRepository.save(pagamento);
                    Log.infof("Pagamento cancelado: pagamentoUuid=%s", pagamento.getUuid());
                });
    }

    /** OSCancelada: cancela os pedidos pendentes e estorna o pagamento já feito (RN-004, RN-026). */
    public void cancelarOuEstornarDaOrdemServico(UUID ordemServicoUuid) {
        Objects.requireNonNull(ordemServicoUuid, "ordemServicoUuid é obrigatório");
        for (Orcamento orcamento : orcamentoRepository.findByOrdemServicoUuid(ordemServicoUuid)) {
            cancelarNaoPagos(orcamento.getUuid());
            pedidoRepository.findByOrcamentoUuid(orcamento.getUuid())
                    .filter(pedido -> pedido.getStatus() == StatusPedidoPagamento.PAGO)
                    .ifPresent(pedido -> estornar(pedido, ordemServicoUuid));
            pagamentoRepository.findByOrcamentoUuid(orcamento.getUuid())
                    .filter(pagamento -> pagamento.getStatus() == StatusPagamento.CONFIRMADO)
                    .ifPresent(pagamento -> estornoManual(pagamento, orcamento, ordemServicoUuid));
        }
    }

    /**
     * Pagamento manual confirmado (RN-004, CR-010): o Billing não consegue estornar sozinho. Emite o evento de
     * estorno, avisa a recepção por WhatsApp e gera o alerta para ela realizar o estorno manual.
     */
    private void estornoManual(Pagamento pagamento, Orcamento orcamento, UUID ordemServicoUuid) {
        efeitos.estornado(orcamento.getUuid(), ordemServicoUuid, pagamento.getUuid(), pagamento.getValor());
        efeitos.estornoManualPendente(pagamento.getUuid(), ordemServicoUuid);
        alerta.estornoManualPendente(String.valueOf(ordemServicoUuid));
        Log.warnf("Pagamento manual confirmado exige estorno manual pela recepção: pagamentoUuid=%s, osUuid=%s",
                pagamento.getUuid(), ordemServicoUuid);
    }

    private void estornar(PedidoPagamento pedido, UUID ordemServicoUuid) {
        gateway.estornarPedido(pedido.getMercadoPagoOrderId());
        pedido.marcarEstornado();
        pedidoRepository.save(pedido);
        efeitos.estornado(pedido.getOrcamentoUuid(), ordemServicoUuid, pedido.getUuid(), pedido.getValor());
        Log.infof("Pagamento estornado por cancelamento da OS: pedidoUuid=%s", pedido.getUuid());
    }
}
