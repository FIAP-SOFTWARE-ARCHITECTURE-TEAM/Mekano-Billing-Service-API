package com.fiap.mekano.billing.rest.api.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record IniciarPagamentoRequest(@NotNull UUID orcamentoUuid) {
}
