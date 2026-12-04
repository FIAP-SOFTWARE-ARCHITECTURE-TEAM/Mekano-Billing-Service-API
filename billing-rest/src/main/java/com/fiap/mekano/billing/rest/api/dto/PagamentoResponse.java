package com.fiap.mekano.billing.rest.api.dto;

import com.fiap.mekano.billing.domain.model.Pagamento;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record PagamentoResponse(
        UUID uuid,
        UUID orcamentoUuid,
        BigDecimal valor,
        String status,
        String referenciaExterna,
        LocalDateTime criadoEm,
        LocalDateTime confirmadoEm
) {
    public static PagamentoResponse from(Pagamento pagamento) {
        return new PagamentoResponse(
                pagamento.getUuid(),
                pagamento.getOrcamentoUuid(),
                pagamento.getValor().valor(),
                pagamento.getStatus().name(),
                pagamento.getReferenciaExterna(),
                pagamento.getCriadoEm(),
                pagamento.getConfirmadoEm());
    }
}
