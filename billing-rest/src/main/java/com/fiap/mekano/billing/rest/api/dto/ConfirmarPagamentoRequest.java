package com.fiap.mekano.billing.rest.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(name = "ConfirmarPagamentoRequest", description = "Dados para confirmação manual do pagamento.")
public record ConfirmarPagamentoRequest(
        @Schema(description = "Referência externa da transação confirmada (por exemplo, ID do meio de "
                + "pagamento). É usada para idempotência da confirmação.",
                example = "TRX-2026-000123")
        @NotBlank @Size(max = 255) String referenciaExterna
) {
}
