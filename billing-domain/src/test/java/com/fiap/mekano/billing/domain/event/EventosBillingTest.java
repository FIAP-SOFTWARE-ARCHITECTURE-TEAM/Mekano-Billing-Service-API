package com.fiap.mekano.billing.domain.event;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.TipoItem;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventosBillingTest {

    private static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 20, 12, 0);
    private final UUID os = UUID.randomUUID();

    @Test
    @DisplayName("OrcamentoGerado traz tipo, valor, itens, prazo e o orçamento substituído (RN-016, RN-043)")
    void orcamentoGerado() {
        UUID peca = UUID.randomUUID();
        Orcamento orcamento = Orcamento.criarInicial("Freio", List.of(new ItemOrcamento("Pastilha",
                new Quantidade(2), Dinheiro.de(new BigDecimal("30.00")), TipoItem.PECA, peca)), os,
                UUID.randomUUID(), AGORA);
        UUID anterior = UUID.randomUUID();

        EventoSaida evento = EventosBilling.orcamentoGerado(orcamento, anterior, AGORA);

        assertEquals("OrcamentoGerado", evento.eventType());
        assertEquals(os, evento.osUuid());
        assertEquals(orcamento.getUuid(), evento.aggregateUuid());
        assertEquals("INICIAL", evento.campos().get("tipo"));
        assertEquals(new BigDecimal("60.00"), evento.campos().get("valorTotal"));
        assertEquals(anterior.toString(), evento.campos().get("substituiOrcamentoUuid"));
        assertEquals("2026-12-23T12:00:00Z", evento.campos().get("expiraEm"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> itens = (List<Map<String, Object>>) evento.campos().get("itens");
        assertEquals(peca.toString(), itens.get(0).get("referenciaUuid"));
        assertEquals("PECA", itens.get(0).get("tipo"));
        assertEquals(2L, itens.get(0).get("quantidade"));
        assertFalse(EventosBilling.orcamentoGerado(orcamento, null, AGORA).campos()
                .containsKey("substituiOrcamentoUuid"));
    }

    @Test
    @DisplayName("aprovado, reprovado com motivo opcional e expirado carregam o tipo do orçamento")
    void aprovadoReprovadoExpirado() {
        Orcamento aprovado = orcamento();
        assertEquals("INICIAL", EventosBilling.orcamentoAprovado(aprovado, AGORA).campos().get("tipo"));
        assertEquals("OrcamentoExpirado", EventosBilling.orcamentoExpirado(aprovado, AGORA).eventType());

        assertFalse(EventosBilling.orcamentoReprovado(aprovado, AGORA).campos().containsKey("motivo"));
        aprovado.reprovar("Caro");
        assertEquals("Caro", EventosBilling.orcamentoReprovado(aprovado, AGORA).campos().get("motivo"));
    }

    @Test
    @DisplayName("PagamentoConfirmado informa entregaLiberada; estorno e cobrança falhou seguem o contrato")
    void pagamento() {
        UUID orcamento = UUID.randomUUID();
        UUID pedido = UUID.randomUUID();
        Dinheiro valor = Dinheiro.de(new BigDecimal("10.00"));

        EventoSaida confirmado = EventosBilling.pagamentoConfirmado(orcamento, os, pedido, valor, AGORA, false);
        assertEquals(false, confirmado.campos().get("entregaLiberada"));
        assertEquals(pedido.toString(), confirmado.campos().get("pedidoUuid"));
        assertEquals(AGORA, confirmado.occurredAt());
        assertEquals("2026-12-20T12:00:00Z", confirmado.campos().get("pagoEm"));
        assertTrue((Boolean) EventosBilling.pagamentoConfirmado(orcamento, os, pedido, valor, AGORA, true)
                .campos().get("entregaLiberada"));

        EventoSaida estornado = EventosBilling.pagamentoEstornado(orcamento, os, pedido, valor, AGORA);
        assertEquals("PagamentoEstornado", estornado.eventType());

        EventoSaida falhou = EventosBilling.cobrancaFalhou(orcamento, os, null, 1, AGORA);
        assertEquals("CobrancaFalhou", falhou.eventType());
        assertEquals("falha na cobrança", falhou.campos().get("motivoFalha"));
        assertNotNull(falhou.eventId());
    }

    @Test
    @DisplayName("instantes saem em UTC, truncados a segundos, no formato YYYY-MM-DDTHH:mm:ssZ (A1)")
    void instanteUtcTruncadoASegundos() {
        assertEquals("2026-12-20T12:00:00Z", EventosBilling.instanteUtc(AGORA));
        assertEquals("2026-12-20T12:34:56Z",
                EventosBilling.instanteUtc(LocalDateTime.of(2026, 12, 20, 12, 34, 56, 987_654_321)));
        assertEquals("2026-01-02T03:04:05Z", EventosBilling.instanteUtc(LocalDateTime.of(2026, 1, 2, 3, 4, 5)));
        assertTrue(EventosBilling.instanteUtc(LocalDateTime.of(2026, 12, 20, 12, 0, 0, 1))
                .matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z"));
    }

    @Test
    @DisplayName("evento sem osUuid ou eventType é recusado")
    void envelopeObrigatorio() {
        assertThrows(DomainException.class,
                () -> new EventoSaida(UUID.randomUUID(), "X", null, UUID.randomUUID(), AGORA, Map.of()));
        assertThrows(DomainException.class,
                () -> new EventoSaida(UUID.randomUUID(), " ", os, UUID.randomUUID(), AGORA, null));
    }

    private Orcamento orcamento() {
        return Orcamento.criarInicial("Orçamento", List.of(new ItemOrcamento("Serviço", new Quantidade(1),
                Dinheiro.de(new BigDecimal("1.00")))), os, UUID.randomUUID(), AGORA);
    }
}
