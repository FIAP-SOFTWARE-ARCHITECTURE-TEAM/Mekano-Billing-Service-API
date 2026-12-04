package com.fiap.mekano.billing.rest.api.dto;

import java.math.BigDecimal;

public record ItemOrcamentoResponse(
        String descricao,
        long quantidade,
        BigDecimal valorUnitario,
        BigDecimal subtotal
) {
}
