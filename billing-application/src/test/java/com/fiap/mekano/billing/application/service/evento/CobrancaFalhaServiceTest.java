package com.fiap.mekano.billing.application.service.evento;

import com.fiap.mekano.billing.domain.event.EventoSaida;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class CobrancaFalhaServiceTest {

    @Mock
    PedidoPagamentoRepositoryPort pedidos;

    @Mock
    EventoSaidaPort outbox;

    @Test
    void publicaCobrancaFalhouSoParaPedidoEmFalha() {
        UUID os = UUID.randomUUID();
        PedidoPagamento falho = PedidoPagamento.criar(UUID.randomUUID(), os, Dinheiro.de(BigDecimal.TEN), "x");
        falho.marcarFalha("timeout");
        PedidoPagamento ok = PedidoPagamento.criar(UUID.randomUUID(), os, Dinheiro.de(BigDecimal.TEN), "y");
        ok.marcarAguardandoPagamento("ORD", "QR", "created");
        when(pedidos.findByUuid(falho.getUuid())).thenReturn(Optional.of(falho));
        when(pedidos.findByUuid(ok.getUuid())).thenReturn(Optional.of(ok));

        new CobrancaFalhaService(pedidos, outbox, Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC))
                .verificar(os, List.of(falho.getUuid(), ok.getUuid()));

        ArgumentCaptor<EventoSaida> evento = ArgumentCaptor.forClass(EventoSaida.class);
        verify(outbox).registrar(evento.capture());
        assertEquals("CobrancaFalhou", evento.getValue().eventType());
        assertEquals(falho.getOrcamentoUuid(), evento.getValue().aggregateUuid());
        verify(outbox, never()).registrar(org.mockito.ArgumentMatchers.argThat(e -> e.aggregateUuid().equals(ok.getOrcamentoUuid())));
    }
}
