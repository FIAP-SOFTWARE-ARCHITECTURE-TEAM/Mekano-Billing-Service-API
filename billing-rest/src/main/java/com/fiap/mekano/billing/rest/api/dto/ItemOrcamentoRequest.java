package com.fiap.mekano.billing.rest.api.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ItemOrcamentoRequest(
        @NotBlank @Size(max = 255) String descricao,
        @NotNull @Positive Long quantidade,
        @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal valorUnitario
) {
}
