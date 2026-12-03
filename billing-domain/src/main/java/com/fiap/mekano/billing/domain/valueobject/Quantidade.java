package com.fiap.mekano.billing.domain.valueobject;

import com.fiap.mekano.billing.domain.exception.DomainException;

public record Quantidade(long valor) {

    public Quantidade {
        if (valor <= 0) {
            throw new DomainException("quantidade deve ser maior que zero");
        }
    }
}
