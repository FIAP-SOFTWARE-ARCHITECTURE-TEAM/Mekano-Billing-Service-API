package com.fiap.mekano.billing.application.service.outbox;

import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import com.fiap.mekano.billing.domain.port.out.EventoPublisherPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort.EventoPendente;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayServiceTest {

    private static final Instant INSTANTE = Instant.parse("2026-12-20T12:00:00Z");
    private static final LocalDateTime AGORA = LocalDateTime.ofInstant(INSTANTE, ZoneOffset.UTC);

    @Mock
    OutboxRelayPort outbox;

    @Mock
    EventoPublisherPort publisher;

    @Mock
    AlertaFalhaPort alerta;

    private OutboxRelayService service() {
        return new OutboxRelayService(outbox, publisher, alerta, Clock.fixed(INSTANTE, ZoneOffset.UTC));
    }

    @Test
    void publicaEmOrdemEMarcaCadaEventoPublicado() {
        UUID os = UUID.randomUUID();
        EventoPendente primeiro = evento("OrcamentoGerado", os);
        EventoPendente segundo = evento("OrcamentoAprovado", os);
        when(outbox.buscarPendentesForUpdate(OutboxRelayService.LOTE_MAXIMO)).thenReturn(List.of(primeiro, segundo));

        int total = service().publicarPendentes();

        assertEquals(2, total);
        InOrder ordem = Mockito.inOrder(publisher, outbox);
        ordem.verify(publisher).publicar(primeiro);
        ordem.verify(outbox).marcarPublicado(primeiro.eventId());
        ordem.verify(publisher).publicar(segundo);
        ordem.verify(outbox).marcarPublicado(segundo.eventId());
        verifyNoInteractions(alerta);
    }

    @Test
    void falhaInterrompeOGrupoDaOsEPreservaAOrdemMasSeguemAsOutrasOs() {
        UUID osQuebrada = UUID.randomUUID();
        UUID osBoa = UUID.randomUUID();
        EventoPendente quebrado = evento("OrcamentoGerado", osQuebrada);
        EventoPendente seguinteDaMesmaOs = evento("OrcamentoAprovado", osQuebrada);
        EventoPendente deOutraOs = evento("OrcamentoGerado", osBoa);
        when(outbox.buscarPendentesForUpdate(OutboxRelayService.LOTE_MAXIMO))
                .thenReturn(List.of(quebrado, seguinteDaMesmaOs, deOutraOs));
        doThrow(new IllegalStateException("fila indisponível")).when(publisher).publicar(quebrado);
        when(outbox.registrarFalha(eq(quebrado.eventId()), anyString(), eq(OutboxRelayService.MAXIMO_TENTATIVAS),
                any())).thenReturn(false);

        int total = service().publicarPendentes();

        assertEquals(1, total);
        verify(outbox, never()).marcarPublicado(quebrado.eventId());
        verify(publisher, never()).publicar(seguinteDaMesmaOs);
        verify(outbox, never()).registrarFalha(eq(seguinteDaMesmaOs.eventId()), anyString(), anyInt(), any());
        verify(outbox).marcarPublicado(deOutraOs.eventId());
        verifyNoInteractions(alerta);
    }

    @Test
    void falhaAgendaProximaTentativaComBackoffCrescentePorEvento() {
        EventoPendente primeiraFalha = new EventoPendente(UUID.randomUUID(), "A", UUID.randomUUID(), "{}", 0, null);
        EventoPendente terceiraFalha = new EventoPendente(UUID.randomUUID(), "B", UUID.randomUUID(), "{}", 2, null);
        when(outbox.buscarPendentesForUpdate(anyInt())).thenReturn(List.of(primeiraFalha, terceiraFalha));
        doThrow(new IllegalStateException("x")).when(publisher).publicar(any());

        service().publicarPendentes();

        verify(outbox).registrarFalha(eq(primeiraFalha.eventId()), anyString(),
                eq(OutboxRelayService.MAXIMO_TENTATIVAS), eq(AGORA.plusSeconds(10)));
        verify(outbox).registrarFalha(eq(terceiraFalha.eventId()), anyString(),
                eq(OutboxRelayService.MAXIMO_TENTATIVAS), eq(AGORA.plusSeconds(40)));
    }

    @Test
    void atrasoDobraAteOTeto() {
        assertEquals(Duration.ofSeconds(10), OutboxRelayService.atraso(0));
        assertEquals(Duration.ofSeconds(20), OutboxRelayService.atraso(1));
        assertEquals(Duration.ofSeconds(160), OutboxRelayService.atraso(4));
        assertEquals(OutboxRelayService.ATRASO_MAXIMO, OutboxRelayService.atraso(9));
        assertEquals(OutboxRelayService.ATRASO_MAXIMO, OutboxRelayService.atraso(500));
        assertEquals(Duration.ofSeconds(10), OutboxRelayService.atraso(-3));
    }

    @Test
    void eventoEmBackoffAindaNaoVencidoSegurasOsSeguintesDaMesmaOs() {
        UUID os = UUID.randomUUID();
        EventoPendente emBackoff = new EventoPendente(UUID.randomUUID(), "A", os, "{}", 1, AGORA.plusSeconds(5));
        EventoPendente seguinte = evento("B", os);
        EventoPendente outraOs = evento("C", UUID.randomUUID());
        when(outbox.buscarPendentesForUpdate(anyInt())).thenReturn(List.of(emBackoff, seguinte, outraOs));

        int total = service().publicarPendentes();

        assertEquals(1, total);
        verify(publisher, never()).publicar(emBackoff);
        verify(publisher, never()).publicar(seguinte);
        verify(publisher).publicar(outraOs);
    }

    @Test
    void eventoComBackoffVencidoEPublicadoNormalmente() {
        EventoPendente vencido = new EventoPendente(UUID.randomUUID(), "A", UUID.randomUUID(), "{}", 1,
                AGORA.minusSeconds(1));
        when(outbox.buscarPendentesForUpdate(anyInt())).thenReturn(List.of(vencido));

        assertEquals(1, service().publicarPendentes());
        verify(outbox).marcarPublicado(vencido.eventId());
    }

    @Test
    void eventoSemOsFormaGrupoPropriosemBloquearOsDemais() {
        EventoPendente semOs = new EventoPendente(UUID.randomUUID(), "A", null, "{}", 0);
        EventoPendente outro = new EventoPendente(UUID.randomUUID(), "B", null, "{}", 0);
        when(outbox.buscarPendentesForUpdate(anyInt())).thenReturn(List.of(semOs, outro));
        doThrow(new IllegalStateException("sem osUuid")).when(publisher).publicar(semOs);

        assertEquals(1, service().publicarPendentes());
        verify(outbox).marcarPublicado(outro.eventId());
    }

    @Test
    void ultimaTentativaViraDefinitivaEAlerta() {
        EventoPendente evento = new EventoPendente(UUID.randomUUID(), "PagamentoConfirmado", UUID.randomUUID(), "{}",
                OutboxRelayService.MAXIMO_TENTATIVAS - 1, null);
        when(outbox.buscarPendentesForUpdate(anyInt())).thenReturn(List.of(evento));
        doThrow(new IllegalStateException("fila indisponível")).when(publisher).publicar(evento);
        when(outbox.registrarFalha(eq(evento.eventId()), anyString(), eq(OutboxRelayService.MAXIMO_TENTATIVAS), any()))
                .thenReturn(true);

        service().publicarPendentes();

        verify(alerta).falhaDefinitivaOutbox("PagamentoConfirmado");
    }

    private EventoPendente evento(String tipo, UUID os) {
        return new EventoPendente(UUID.randomUUID(), tipo, os, "{}", 0);
    }
}
