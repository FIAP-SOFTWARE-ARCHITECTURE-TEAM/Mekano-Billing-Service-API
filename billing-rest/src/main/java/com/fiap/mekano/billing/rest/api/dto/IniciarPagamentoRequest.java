package com.fiap.mekano.billing.rest.api.dto;

import jakarta.validation.constraints.NotNull;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.util.UUID;

@Schema(name = "IniciarPagamentoRequest", description = "Orçamento aprovado para o qual o pagamento será iniciado.")
public record IniciarPagamentoRequest(
        @Schema(description = "UUID interno do orçamento no Billing. Não é o UUID da OS.",
                example = "9b2f7c1e-4a3d-4e6f-8c21-5d0e9a7b3c14")
        @NotNull UUID orcamentoUuid
) {
}
