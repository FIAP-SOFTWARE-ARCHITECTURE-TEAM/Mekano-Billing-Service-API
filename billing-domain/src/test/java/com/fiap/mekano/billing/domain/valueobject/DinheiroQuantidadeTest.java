package com.fiap.mekano.billing.domain.valueobject;

import com.fiap.mekano.billing.domain.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("Value objects financeiros")
class DinheiroQuantidadeTest {

    @Test
    @DisplayName("dinheiro rejeita valor nulo ou negativo")
    void rejeitaDinheiroInvalido() {
        assertThrows(DomainException.class, () -> Dinheiro.de(null));
        assertThrows(DomainException.class, () -> Dinheiro.de(new BigDecimal("-0.01")));
    }

    @Test
    @DisplayName("quantidade deve ser positiva")
    void rejeitaQuantidadeInvalida() {
        assertThrows(DomainException.class, () -> new Quantidade(0));
        assertThrows(DomainException.class, () -> new Quantidade(-1));
    }

    @Test
    @DisplayName("subtotal é calculado com precisão decimal")
    void multiplicaDinheiroPorQuantidade() {
        Dinheiro subtotal = Dinheiro.de(new BigDecimal("19.95")).multiplicar(new Quantidade(3));

        assertEquals(new BigDecimal("59.85"), subtotal.valor());
    }

    @Test
    @DisplayName("dinheiro normaliza escala e aceita o limite NUMERIC(19,2)")
    void normalizaEscalaEPermiteLimiteNumerico() {
        assertEquals(new BigDecimal("12.30"), Dinheiro.de(new BigDecimal("12.3")).valor());
        assertEquals(new BigDecimal("99999999999999999.99"),
                Dinheiro.de(new BigDecimal("99999999999999999.99")).valor());
    }

    @Test
    @DisplayName("dinheiro rejeita escala não representável e precisão acima do limite")
    void rejeitaEscalaEPrecisaoNaoRepresentaveis() {
        assertThrows(DomainException.class, () -> Dinheiro.de(new BigDecimal("1.001")));
        assertThrows(DomainException.class, () -> Dinheiro.de(new BigDecimal("100000000000000000.00")));
    }

    @Test
    @DisplayName("multiplicação e soma rejeitam totais acima de NUMERIC(19,2)")
    void rejeitaOverflowEmOperacoesMonetarias() {
        Dinheiro limite = Dinheiro.de(new BigDecimal("99999999999999999.99"));

        assertThrows(DomainException.class, () -> limite.multiplicar(new Quantidade(2)));
        assertThrows(DomainException.class, () -> limite.somar(Dinheiro.de(new BigDecimal("0.01"))));
    }
}
