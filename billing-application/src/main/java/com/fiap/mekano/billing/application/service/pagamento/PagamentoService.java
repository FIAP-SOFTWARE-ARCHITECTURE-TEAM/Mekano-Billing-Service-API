package com.fiap.mekano.billing.application.service.pagamento;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.UUID;

@ApplicationScoped
public class PagamentoService {

    private final OrcamentoRepositoryPort orcamentoRepository;
    private final PagamentoRepositoryPort pagamentoRepository;
    private final PedidoPagamentoRepositoryPort pedidoRepository;
    private final PagamentoEfeitos efeitos;

    @Inject
    public PagamentoService(OrcamentoRepositoryPort orcamentoRepository,
                            PagamentoRepositoryPort pagamentoRepository,
                            PedidoPagamentoRepositoryPort pedidoRepository,
                            PagamentoEfeitos efeitos) {
        this.orcamentoRepository = orcamentoRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.pedidoRepository = pedidoRepository;
        this.efeitos = efeitos;
    }

    @Transactional
    public Pagamento iniciar(UUID orcamentoUuid) {
        Log.infof("Iniciando pagamento: orcamentoUuid=%s", orcamentoUuid);
        Orcamento orcamento = orcamentoRepository.findByUuidForUpdate(orcamentoUuid)
                .orElseThrow(() -> {
                    Log.warnf("Orçamento não encontrado para pagamento: orcamentoUuid=%s", orcamentoUuid);
                    return new DomainException(404, "orçamento não encontrado: " + orcamentoUuid);
                });
        if (orcamento.getStatus() != StatusOrcamento.APROVADO) {
            Log.warnf("Pagamento rejeitado: orcamentoUuid=%s, statusOrcamento=%s",
                    orcamentoUuid, orcamento.getStatus());
            throw new DomainException(409, "pagamento só pode ser iniciado para orçamento aprovado");
        }

        var existente = pagamentoRepository.findByOrcamentoUuid(orcamentoUuid);
        if (existente.isPresent()) {
            Log.infof("Início de pagamento em replay (idempotente): orcamentoUuid=%s", orcamentoUuid);
            return existente.get();
        }
        exigirSemPedidoPago(orcamentoUuid);

        Pagamento pagamento;
        try {
            pagamento = Pagamento.criar(orcamentoUuid, orcamento.getValorTotal());
        } catch (DomainException exception) {
            Log.warnf("Início de pagamento rejeitado: orcamentoUuid=%s, detalhe=%s",
                    orcamentoUuid, exception.getMessage());
            throw exception;
        }
        Pagamento salvo = pagamentoRepository.save(pagamento);
        Log.infof("Pagamento iniciado: pagamentoUuid=%s, orcamentoUuid=%s",
                salvo.getUuid(), salvo.getOrcamentoUuid());
        return salvo;
    }

    @Transactional
    public Pagamento confirmar(UUID pagamentoUuid, String referenciaExterna) {
        Log.infof("Confirmando pagamento: pagamentoUuid=%s", pagamentoUuid);
        Pagamento pagamento = pagamentoRepository.findByUuidForUpdate(pagamentoUuid)
                .orElseThrow(() -> {
                    Log.warnf("Pagamento não encontrado: pagamentoUuid=%s", pagamentoUuid);
                    return new DomainException(404, "pagamento não encontrado: " + pagamentoUuid);
                });
        String referenciaNormalizada = normalizarReferencia(pagamentoUuid, referenciaExterna);

        if (pagamento.getStatus() == StatusPagamento.CONFIRMADO) {
            if (pagamento.getReferenciaExterna().equals(referenciaNormalizada)) {
                Log.infof("Confirmação em replay (idempotente): pagamentoUuid=%s", pagamentoUuid);
                return pagamento;
            }
            Log.warnf("Confirmação rejeitada: pagamentoUuid=%s, motivo=referencia_conflitante", pagamentoUuid);
            throw new DomainException(409, "pagamento já confirmado com outra referência externa");
        }
        if (pagamento.getStatus() != StatusPagamento.AGUARDANDO_PAGAMENTO) {
            Log.warnf("Confirmação rejeitada: pagamentoUuid=%s, status=%s",
                    pagamentoUuid, pagamento.getStatus());
            throw new DomainException(409, "estado do pagamento não permite confirmação");
        }
        // RN-023: com o pedido do Mercado Pago já pago, esta confirmação seria o pagamento excedente (ERR-058).
        if (temPedidoPago(pagamento.getOrcamentoUuid())) {
            Log.warnf("Confirmação manual duplicada recusada: pagamentoUuid=%s", pagamentoUuid);
            throw new DomainException(409, "já existe pagamento válido para este orçamento");
        }

        PagamentoConfirmadoEvent evento = pagamento.confirmar(referenciaNormalizada);
        Pagamento salvo = pagamentoRepository.save(pagamento);
        efeitos.confirmado(salvo.getOrcamentoUuid(), null, salvo.getUuid(), salvo.getValor(),
                evento.confirmadoEm());
        Log.infof("Pagamento confirmado: pagamentoUuid=%s", salvo.getUuid());
        return salvo;
    }

    public Pagamento buscar(UUID uuid) {
        return buscarObrigatorio(uuid);
    }

    private Pagamento buscarObrigatorio(UUID uuid) {
        return pagamentoRepository.findByUuid(uuid)
                .orElseThrow(() -> {
                    Log.warnf("Pagamento não encontrado: pagamentoUuid=%s", uuid);
                    return new DomainException(404, "pagamento não encontrado: " + uuid);
                });
    }

    private void exigirSemPedidoPago(UUID orcamentoUuid) {
        if (temPedidoPago(orcamentoUuid)) {
            throw new DomainException(409, "já existe pagamento válido para este orçamento");
        }
    }

    private boolean temPedidoPago(UUID orcamentoUuid) {
        return pedidoRepository.findByOrcamentoUuid(orcamentoUuid)
                .map(pedido -> pedido.getStatus() == StatusPedidoPagamento.PAGO)
                .orElse(false);
    }

    private String normalizarReferencia(UUID pagamentoUuid, String referencia) {
        if (referencia == null || referencia.isBlank()) {
            Log.warnf("Confirmação rejeitada: pagamentoUuid=%s, motivo=referencia_ausente", pagamentoUuid);
            throw new DomainException(400, "referência externa do pagamento é obrigatória");
        }
        return referencia.strip();
    }
}
