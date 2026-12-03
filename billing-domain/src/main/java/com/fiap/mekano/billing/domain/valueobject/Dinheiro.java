package com.fiap.mekano.billing.domain.valueobject;

import com.fiap.mekano.billing.domain.exception.DomainException;

import java.math.BigDecimal;
import java.util.Objects;

public record Dinheiro(BigDecimal valor) {

    public Dinheiro {
        if (valor == null) {
            throw new DomainException("valor monetário não pode ser nulo");
        }
        if (valor.signum() < 0) {
            throw new DomainException("valor monetário não pode ser negativo");
        }
    }

    public static Dinheiro de(BigDecimal valor) {
        return new Dinheiro(valor);
    }

    public static Dinheiro zero() {
        return new Dinheiro(BigDecimal.ZERO);
    }

    public boolean ehZero() {
        return valor.signum() == 0;
    }

    public Dinheiro somar(Dinheiro outro) {
        Objects.requireNonNull(outro, "outro valor não pode ser nulo");
        return new Dinheiro(valor.add(outro.valor));
    }

    public Dinheiro multiplicar(Quantidade quantidade) {
        Objects.requireNonNull(quantidade, "quantidade não pode ser nula");
        return new Dinheiro(valor.multiply(BigDecimal.valueOf(quantidade.valor())));
    }
}
