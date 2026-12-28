package com.fiap.mekano.billing.domain.model;

public enum StatusOrcamento {
    PENDENTE,
    APROVADO,
    REPROVADO,
    EXPIRADO,
    /** Orçamento aprovado cancelado e substituído por outro após recusa de reserva (RN-043, proposto). */
    CANCELADO
}
