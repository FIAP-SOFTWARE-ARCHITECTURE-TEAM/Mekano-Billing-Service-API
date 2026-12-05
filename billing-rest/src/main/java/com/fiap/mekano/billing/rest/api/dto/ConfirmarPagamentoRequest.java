package com.fiap.mekano.billing.rest.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfirmarPagamentoRequest(
        @NotBlank @Size(max = 255) String referenciaExterna
) {
}
