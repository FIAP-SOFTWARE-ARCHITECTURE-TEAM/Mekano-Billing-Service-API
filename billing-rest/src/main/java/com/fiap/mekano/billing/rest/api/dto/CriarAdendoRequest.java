package com.fiap.mekano.billing.rest.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.util.List;

@Schema(name = "CriarAdendoRequest", description = "Adendo emitido a pedido do mecânico (RN-020). Rota proposta.")
public record CriarAdendoRequest(
        @Schema(description = "Descrição do adendo.", example = "Troca adicional de pastilhas")
        @NotBlank @Size(max = 255) String descricao,
        @Schema(description = "Somente os itens novos; o orçamento original não é reenviado.")
        @NotEmpty @Size(max = 100) List<@NotNull @Valid ItemAdendoRequest> itens
) {
}
