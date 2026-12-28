package com.fiap.mekano.billing.domain.valueobject;

import com.fiap.mekano.billing.domain.exception.ValidacaoException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

public record Dinheiro(BigDecimal valor) {

    private static final int PRECISAO = 19;
    private static final int ESCALA = 2;

    public Dinheiro {
        if (valor == null) {
            throw new ValidacaoException("valor monetário não pode ser nulo");
        }
        try {
            valor = valor.setScale(ESCALA, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new ValidacaoException("valor monetário deve possuir no máximo duas casas decimais");
        }
        if (valor.signum() < 0) {
            throw new ValidacaoException("valor monetário não pode ser negativo");
        }
        if (valor.precision() > PRECISAO) {
            throw new ValidacaoException("valor monetário excede o limite NUMERIC(19,2)");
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
