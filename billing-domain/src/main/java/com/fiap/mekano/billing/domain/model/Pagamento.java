package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.EstadoInvalidoException;
import com.fiap.mekano.billing.domain.exception.ValidacaoException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

public final class Pagamento {

    private final UUID uuid;
    private final UUID orcamentoUuid;
    private final Dinheiro valor;
    private final LocalDateTime criadoEm;
    private StatusPagamento status;
    private String referenciaExterna;
    private LocalDateTime confirmadoEm;

    private Pagamento(UUID uuid, UUID orcamentoUuid, Dinheiro valor, StatusPagamento status,
                      String referenciaExterna, LocalDateTime criadoEm, LocalDateTime confirmadoEm) {
        if (uuid == null || orcamentoUuid == null || valor == null || status == null || criadoEm == null) {
            throw new ValidacaoException("identificadores, valor, status e data de criação são obrigatórios");
        }
        this.uuid = uuid;
        this.orcamentoUuid = orcamentoUuid;
        this.valor = valor;
        if (valor.ehZero()) {
            throw new ValidacaoException("valor do pagamento deve ser maior que zero");
        }
        this.status = status;
        this.referenciaExterna = normalizarReferenciaOpcional(referenciaExterna);
        this.criadoEm = criadoEm;
        this.confirmadoEm = confirmadoEm;
        validarEstado();
    }

    public static Pagamento criar(UUID orcamentoUuid, Dinheiro valor) {
        return new Pagamento(
                UUID.randomUUID(),
                orcamentoUuid,
                valor,
                StatusPagamento.AGUARDANDO_PAGAMENTO,
                null,
                LocalDateTime.now(ZoneOffset.UTC),
                null
        );
    }

    public static Pagamento reconstituir(UUID uuid, UUID orcamentoUuid, Dinheiro valor, StatusPagamento status,
                                         String referenciaExterna, LocalDateTime criadoEm,
                                         LocalDateTime confirmadoEm) {
        return new Pagamento(uuid, orcamentoUuid, valor, status, referenciaExterna, criadoEm, confirmadoEm);
    }

    public PagamentoConfirmadoEvent confirmar(String referenciaExterna) {
        exigirAguardandoPagamento("confirmar");
        this.referenciaExterna = normalizarReferenciaObrigatoria(referenciaExterna);
        this.confirmadoEm = LocalDateTime.now(ZoneOffset.UTC);
        this.status = StatusPagamento.CONFIRMADO;
        return new PagamentoConfirmadoEvent(uuid, orcamentoUuid, null, this.referenciaExterna, valor, confirmadoEm);
    }

    public void cancelar() {
        exigirAguardandoPagamento("cancelar");
        this.status = StatusPagamento.CANCELADO;
    }

    private void exigirAguardandoPagamento(String operacao) {
        if (status != StatusPagamento.AGUARDANDO_PAGAMENTO) {
            throw new EstadoInvalidoException("não é possível " + operacao + " pagamento com status " + status);
        }
    }

    private static String normalizarReferenciaObrigatoria(String referencia) {
        if (referencia == null || referencia.isBlank()) {
            throw new ValidacaoException("referência externa do pagamento é obrigatória");
        }
        return referencia.strip();
    }

    private static String normalizarReferenciaOpcional(String referencia) {
        return referencia == null ? null : normalizarReferenciaObrigatoria(referencia);
    }

    private void validarEstado() {
        if (status == StatusPagamento.CONFIRMADO) {
            if (referenciaExterna == null || confirmadoEm == null) {
                throw new ValidacaoException("pagamento confirmado exige referência externa e data de confirmação");
            }
        } else if (referenciaExterna != null || confirmadoEm != null) {
            throw new ValidacaoException("pagamento não confirmado não pode possuir dados de confirmação");
        }
    }

    public UUID getUuid() {
        return uuid;
    }

    public UUID getOrcamentoUuid() {
        return orcamentoUuid;
    }

    public Dinheiro getValor() {
        return valor;
    }

    public StatusPagamento getStatus() {
        return status;
    }

    public String getReferenciaExterna() {
        return referenciaExterna;
    }

    public LocalDateTime getCriadoEm() {
        return criadoEm;
    }

    public LocalDateTime getConfirmadoEm() {
        return confirmadoEm;
    }
}
