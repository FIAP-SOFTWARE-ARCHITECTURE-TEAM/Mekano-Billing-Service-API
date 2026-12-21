package com.fiap.mekano.billing.application.service.aviso;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MensagensAvisoTest {

    @Test
    void textosCarregamValorEPrazoSemDadoPessoal() {
        assertTrue(MensagensAviso.orcamentoGerado(new BigDecimal("1234.50")).contains("1.234,50"));
        assertTrue(MensagensAviso.orcamentoGerado(BigDecimal.TEN).contains("72 horas"));
        assertTrue(MensagensAviso.orcamentoAprovado().contains("aprovação"));
        assertTrue(MensagensAviso.orcamentoExpirado().contains("expirou"));
        assertTrue(MensagensAviso.pagamentoConfirmado(BigDecimal.TEN, true).endsWith("Obrigado!"));
        assertTrue(MensagensAviso.pagamentoConfirmado(BigDecimal.TEN, false).contains("adendos"));
        UUID os = UUID.randomUUID();
        assertTrue(MensagensAviso.pagamentoRecusadoOuExpirado(os).contains(os.toString()));
    }
}
