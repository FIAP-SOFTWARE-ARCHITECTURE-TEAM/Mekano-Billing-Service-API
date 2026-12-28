package com.fiap.mekano.billing.rest.api.dto;

import jakarta.validation.constraints.Size;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(name = "ReprovarOrcamentoRequest", description = "Corpo opcional da reprovação (RN-019).")
public record ReprovarOrcamentoRequest(
        @Schema(description = "Motivo opcional da reprovação; segue no evento OrcamentoReprovado.",
                example = "Valor acima do esperado")
        @Size(max = 255) String motivo
) {
}
