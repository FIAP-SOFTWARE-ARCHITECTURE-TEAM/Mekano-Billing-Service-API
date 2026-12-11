package com.fiap.mekano.billing.rest.api.dto;

import com.fiap.mekano.billing.domain.model.Pagamento;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Schema(name = "PagamentoResponse", description = "Pagamento manual do Billing.")
public record PagamentoResponse(
        @Schema(description = "UUID interno do pagamento no Billing. É este valor que deve ser usado em "
                + "/pagamentos/{pagamentoUuid}. Não é o UUID do orçamento.",
                example = "c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f")
        UUID uuid,
        @Schema(description = "UUID interno do orçamento pago.",
                example = "9b2f7c1e-4a3d-4e6f-8c21-5d0e9a7b3c14")
        UUID orcamentoUuid,
        @Schema(description = "Valor do pagamento, em reais (BRL).", example = "150.00")
        BigDecimal valor,
        @Schema(description = "Status do pagamento: AGUARDANDO_PAGAMENTO, CONFIRMADO ou CANCELADO.",
                example = "AGUARDANDO_PAGAMENTO")
        String status,
        @Schema(description = "Referência externa informada na confirmação.", example = "TRX-2026-000123")
        String referenciaExterna,
        @Schema(description = "Data/hora de criação do pagamento.")
        LocalDateTime criadoEm,
        @Schema(description = "Data/hora da confirmação do pagamento.")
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
