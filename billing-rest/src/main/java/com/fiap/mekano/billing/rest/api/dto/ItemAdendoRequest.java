package com.fiap.mekano.billing.rest.api.dto;

import com.fiap.mekano.billing.domain.model.TipoItem;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.UUID;

// A OS exige referenciaUuid e tipo para incluir o item do adendo (evento OrcamentoGerado).
@Schema(name = "ItemAdendoRequest", description = "Item novo do adendo (RN-020).")
public record ItemAdendoRequest(
        @Schema(description = "UUID da peça ou do serviço no catálogo.")
        @NotNull UUID referenciaUuid,
        @Schema(description = "Natureza do item.")
        @NotNull TipoItem tipo,
        @NotBlank @Size(max = 255) String descricao,
        @NotNull @Positive Long quantidade,
        @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal valorUnitario
) {
}
