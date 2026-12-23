package com.fiap.mekano.billing.application.service.entrega;

import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.model.TipoOrcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.UUID;

/**
 * Apura a liberação da entrega (RN-059): só com o orçamento original e todos os adendos aprovados pagos.
 * O resultado vai no campo {@code entregaLiberada} do {@code PagamentoConfirmado}; a OS apenas o aplica.
 */
@ApplicationScoped
public class EntregaLiberadaService {

    private final OrcamentoRepositoryPort orcamentoRepository;
    private final PedidoPagamentoRepositoryPort pedidoRepository;
    private final PagamentoRepositoryPort pagamentoRepository;

    @Inject
    public EntregaLiberadaService(OrcamentoRepositoryPort orcamentoRepository,
                                  PedidoPagamentoRepositoryPort pedidoRepository,
                                  PagamentoRepositoryPort pagamentoRepository) {
        this.orcamentoRepository = orcamentoRepository;
        this.pedidoRepository = pedidoRepository;
        this.pagamentoRepository = pagamentoRepository;
    }

    public boolean entregaLiberada(UUID ordemServicoUuid) {
        if (ordemServicoUuid == null) {
            return false;
        }
        List<Orcamento> aprovados = orcamentoRepository.findByOrdemServicoUuid(ordemServicoUuid).stream()
                .filter(orcamento -> orcamento.getStatus() == StatusOrcamento.APROVADO)
                .toList();
        boolean temOriginal = aprovados.stream().anyMatch(o -> o.getTipo() == TipoOrcamento.INICIAL);
        return temOriginal && aprovados.stream().allMatch(this::estaPago);
    }

    private boolean estaPago(Orcamento orcamento) {
        boolean pedidoPago = pedidoRepository.findByOrcamentoUuid(orcamento.getUuid())
                .map(pedido -> pedido.getStatus() == StatusPedidoPagamento.PAGO)
                .orElse(false);
        if (pedidoPago) {
            return true;
        }
        return pagamentoRepository.findByOrcamentoUuid(orcamento.getUuid())
                .map(pagamento -> pagamento.getStatus() == StatusPagamento.CONFIRMADO)
                .orElse(false);
    }
}
