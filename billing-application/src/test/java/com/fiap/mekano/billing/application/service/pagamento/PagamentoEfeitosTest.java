package com.fiap.mekano.billing.application.service.pagamento;

import com.fiap.mekano.billing.application.service.aviso.AvisoWhatsappService;
import com.fiap.mekano.billing.application.service.entrega.EntregaLiberadaService;
import com.fiap.mekano.billing.domain.event.EventoSaida;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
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
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PagamentoEfeitosTest {

    static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 20, 12, 0);

    @Mock
    OrcamentoRepositoryPort orcamentos;

    @Mock
    EventoSaidaPort outbox;

    @Mock
    EntregaLiberadaService entrega;

    @Mock
    AvisoWhatsappService avisos;

    PagamentoEfeitos efeitos;
    UUID os = UUID.randomUUID();
    UUID cliente = UUID.randomUUID();
    Dinheiro valor = Dinheiro.de(new BigDecimal("80.00"));

    @BeforeEach
    void setUp() {
        efeitos = new PagamentoEfeitos(orcamentos, outbox, entrega, avisos,
                Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void confirmadoPublicaEntregaLiberadaEAvisaOCliente() {
        Orcamento orcamento = orcamento();
        when(orcamentos.findByUuid(orcamento.getUuid())).thenReturn(Optional.of(orcamento));
        when(entrega.entregaLiberada(os)).thenReturn(true);

        efeitos.confirmado(orcamento.getUuid(), null, UUID.randomUUID(), valor, AGORA);

        ArgumentCaptor<EventoSaida> evento = ArgumentCaptor.forClass(EventoSaida.class);
        verify(outbox).registrar(evento.capture());
        assertEquals("PagamentoConfirmado", evento.getValue().eventType());
        assertEquals(true, evento.getValue().campos().get("entregaLiberada"));
        verify(avisos).avisarCliente(eq(evento.getValue().eventId()), eq("PagamentoConfirmado"), eq(os), eq(cliente),
                any());
    }

    @Test
    void confirmadoSemOsNaoPublica() {
        UUID orcamento = UUID.randomUUID();
        when(orcamentos.findByUuid(orcamento)).thenReturn(Optional.empty());

        efeitos.confirmado(orcamento, null, UUID.randomUUID(), valor, AGORA);

        verifyNoInteractions(outbox, avisos, entrega);
    }

    @Test
    void confirmadoUsaAOsInformadaQuandoOOrcamentoNaoExiste() {
        UUID orcamento = UUID.randomUUID();
        when(orcamentos.findByUuid(orcamento)).thenReturn(Optional.empty());
        when(entrega.entregaLiberada(os)).thenReturn(false);

        efeitos.confirmado(orcamento, os, UUID.randomUUID(), valor, AGORA);

        verify(outbox).registrar(any(EventoSaida.class));
    }

    @Test
    void estornadoPublicaPagamentoEstornado() {
        Orcamento orcamento = orcamento();
        when(orcamentos.findByUuid(orcamento.getUuid())).thenReturn(Optional.of(orcamento));

        efeitos.estornado(orcamento.getUuid(), null, UUID.randomUUID(), valor);

        ArgumentCaptor<EventoSaida> evento = ArgumentCaptor.forClass(EventoSaida.class);
        verify(outbox).registrar(evento.capture());
        assertEquals("PagamentoEstornado", evento.getValue().eventType());

        UUID semOs = UUID.randomUUID();
        when(orcamentos.findByUuid(semOs)).thenReturn(Optional.empty());
        efeitos.estornado(semOs, null, UUID.randomUUID(), valor);
    }

    @Test
    void recusadoOuExpiradoAvisaARecepcaoComEventIdDeterministico() {
        UUID pedido = UUID.randomUUID();

        efeitos.recusadoOuExpirado(pedido, os, "expirado");
        efeitos.recusadoOuExpirado(pedido, os, "expirado");
        efeitos.recusadoOuExpirado(pedido, null, "expirado");

        ArgumentCaptor<UUID> ids = ArgumentCaptor.forClass(UUID.class);
        verify(avisos, org.mockito.Mockito.times(2)).avisarRecepcao(ids.capture(), eq("PagamentoRecusadoOuExpirado"),
                eq(os), any());
        assertEquals(ids.getAllValues().get(0), ids.getAllValues().get(1));
    }

    private Orcamento orcamento() {
        return Orcamento.criarInicial("Inicial", List.of(new ItemOrcamento("Serviço", new Quantidade(1), valor)),
                os, cliente, AGORA);
    }
}
