package com.fiap.mekano.billing.domain.model;

public enum StatusPedidoPagamento {
    PENDENTE,
    AGUARDANDO_PAGAMENTO,
    PAGO,
    FALHA,
    CANCELADO,
    EXPIRADO,
    ESTORNADO;

    public boolean permiteRetentativa() {
        return this == PENDENTE || this == FALHA;
    }

    public boolean estaFinalizado() {
        return this == PAGO || this == CANCELADO || this == EXPIRADO || this == ESTORNADO;
    }
}
