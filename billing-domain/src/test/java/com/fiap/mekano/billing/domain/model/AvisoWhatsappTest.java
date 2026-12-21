package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AvisoWhatsappTest {

    private static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 20, 12, 0);
    private static final List<Duration> INTERVALOS =
            List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15));

    @Test
    @DisplayName("falha do envio inicial agenda o 1º reenvio em 1 minuto, sem contar reenvio")
    void falhaInicialAgendaPrimeiroReenvio() {
        AvisoWhatsapp aviso = aviso();

        boolean definitiva = aviso.registrarFalha("timeout", AGORA, INTERVALOS);

        assertFalse(definitiva);
        assertEquals(StatusAviso.FALHA, aviso.getStatus());
        assertEquals(0, aviso.getTentativas());
        assertEquals(AGORA.plusMinutes(1), aviso.getProximaTentativaEm());
    }

    @Test
    @DisplayName("3 reenvios após 1, 5 e 15 minutos; o 3º que falha é definitivo (RN-028)")
    void tresReenviosEDepoisFalhaDefinitiva() {
        AvisoWhatsapp aviso = aviso();
        aviso.registrarFalha("e0", AGORA, INTERVALOS);

        assertFalse(aviso.registrarFalha("e1", AGORA, INTERVALOS));
        assertEquals(1, aviso.getTentativas());
        assertEquals(AGORA.plusMinutes(5), aviso.getProximaTentativaEm());

        assertFalse(aviso.registrarFalha("e2", AGORA, INTERVALOS));
        assertEquals(2, aviso.getTentativas());
        assertEquals(AGORA.plusMinutes(15), aviso.getProximaTentativaEm());

        assertTrue(aviso.registrarFalha("e3", AGORA, INTERVALOS));
        assertEquals(3, aviso.getTentativas());
        assertEquals(StatusAviso.FALHA_DEFINITIVA, aviso.getStatus());
        assertNull(aviso.getProximaTentativaEm());
        assertThrows(DomainException.class, () -> aviso.registrarFalha("x", AGORA, INTERVALOS));
    }

    @Test
    @DisplayName("envio com sucesso limpa o erro e encerra o aviso")
    void sucessoEncerra() {
        AvisoWhatsapp aviso = aviso();
        aviso.registrarFalha("timeout", AGORA, INTERVALOS);

        aviso.marcarEnviado(AGORA.plusMinutes(1));

        assertEquals(StatusAviso.ENVIADO, aviso.getStatus());
        assertNull(aviso.getUltimoErro());
        assertNull(aviso.getProximaTentativaEm());
        assertEquals(AGORA.plusMinutes(1), aviso.getEnviadoEm());
        assertThrows(DomainException.class, () -> aviso.marcarEnviado(AGORA));
    }

    @Test
    @DisplayName("erro longo é truncado em 500 caracteres e intervalos inválidos são recusados")
    void validacoes() {
        AvisoWhatsapp aviso = aviso();
        aviso.registrarFalha("x".repeat(900), AGORA, INTERVALOS);
        assertEquals(500, aviso.getUltimoErro().length());

        assertThrows(DomainException.class, () -> aviso.registrarFalha("x", AGORA, List.of()));
        assertThrows(DomainException.class, () -> AvisoWhatsapp.criar(UUID.randomUUID(), "OrcamentoGerado",
                UUID.randomUUID(), null, DestinatarioAviso.CLIENTE, "texto", AGORA));
        assertThrows(DomainException.class, () -> AvisoWhatsapp.criar(UUID.randomUUID(), "OrcamentoGerado",
                UUID.randomUUID(), null, DestinatarioAviso.RECEPCAO, " ", AGORA));
        assertEquals(AvisoWhatsapp.criar(UUID.randomUUID(), "PagamentoRecusadoOuExpirado", UUID.randomUUID(), null,
                DestinatarioAviso.RECEPCAO, "texto", AGORA).getStatus(), StatusAviso.PENDENTE);
    }

    private AvisoWhatsapp aviso() {
        return AvisoWhatsapp.criar(UUID.randomUUID(), "OrcamentoGerado", UUID.randomUUID(), UUID.randomUUID(),
                DestinatarioAviso.CLIENTE, "Mekano: teste", AGORA);
    }
}
