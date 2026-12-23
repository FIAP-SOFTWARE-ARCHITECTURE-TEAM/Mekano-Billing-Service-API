package com.fiap.mekano.billing.application.service.orcamento;

import com.fiap.mekano.billing.application.service.aviso.AvisoWhatsappService;
import com.fiap.mekano.billing.domain.event.EventoSaida;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class OrcamentoNotificadorTest {

    static final Instant AGORA = Instant.parse("2026-12-20T12:00:00Z");
    static final LocalDateTime AGORA_LOCAL = LocalDateTime.ofInstant(AGORA, ZoneOffset.UTC);

    @Mock
    EventoSaidaPort outbox;

    @Mock
    AvisoWhatsappService avisos;

    OrcamentoNotificador notificador;
    UUID os = UUID.randomUUID();
    UUID cliente = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        notificador = new OrcamentoNotificador(outbox, avisos, Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    @Test
    void geradoPublicaEventoEAvisaOClienteComOValor() {
        Orcamento orcamento = orcamento(os);

        notificador.gerado(orcamento, null);

        ArgumentCaptor<EventoSaida> evento = ArgumentCaptor.forClass(EventoSaida.class);
        verify(outbox).registrar(evento.capture());
        assertEquals("OrcamentoGerado", evento.getValue().eventType());
        verify(avisos).avisarCliente(eq(evento.getValue().eventId()), eq("OrcamentoGerado"), eq(os), eq(cliente),
                contains("72 horas"));
    }

    @Test
    void aprovadoReprovadoEExpiradoPublicamEventosEAvisamQuandoPrevisto() {
        Orcamento orcamento = orcamento(os);

        notificador.aprovado(orcamento);
        notificador.reprovado(orcamento);
        notificador.expirado(orcamento);

        ArgumentCaptor<EventoSaida> eventos = ArgumentCaptor.forClass(EventoSaida.class);
        verify(outbox, org.mockito.Mockito.times(3)).registrar(eventos.capture());
        assertEquals(List.of("OrcamentoAprovado", "OrcamentoReprovado", "OrcamentoExpirado"),
                eventos.getAllValues().stream().map(EventoSaida::eventType).toList());
        verify(avisos).avisarCliente(any(), eq("OrcamentoAprovado"), eq(os), eq(cliente), any());
        verify(avisos).avisarCliente(any(), eq("OrcamentoExpirado"), eq(os), eq(cliente), contains("expirou"));
    }

    @Test
    void reavisoDoAdendoUsaOEventoDeOrigem() {
        UUID origem = UUID.randomUUID();
        Orcamento orcamento = orcamento(os);

        notificador.reavisarGerado(orcamento, origem);

        verify(avisos).avisarCliente(eq(origem), eq("OrcamentoGerado"), eq(os), eq(cliente), any());
        verifyNoInteractions(outbox);
    }

    @Test
    void orcamentoSemOsNaoGeraEventoNemAviso() {
        Orcamento avulso = orcamento(null);

        notificador.gerado(avulso, null);
        notificador.aprovado(avulso);
        notificador.reprovado(avulso);
        notificador.expirado(avulso);

        verifyNoInteractions(outbox, avisos);
        assertTrue(avulso.getOrdemServicoUuid() == null);
    }

    private Orcamento orcamento(UUID osUuid) {
        return Orcamento.criarInicial("Orçamento", List.of(new ItemOrcamento("Serviço", new Quantidade(1),
                Dinheiro.de(new BigDecimal("100.00")))), osUuid, cliente, AGORA_LOCAL);
    }
}
