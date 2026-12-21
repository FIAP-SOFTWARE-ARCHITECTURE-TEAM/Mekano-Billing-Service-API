package com.fiap.mekano.billing.application.service.pedidopagamento;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MercadoPagoWebhookServiceTest {

    static final String SEGREDO = "segredo-de-teste";
    static final Instant AGORA = Instant.parse("2026-12-20T12:00:00Z");
    static final String TS = String.valueOf(AGORA.toEpochMilli());

    @Mock
    PedidoPagamentoRepositoryPort pedidos;

    @Mock
    PedidoPagamentoService pedidoService;

    Optional<String> segredo = Optional.of(SEGREDO);
    MercadoPagoWebhookService service;

    @BeforeEach
    void setUp() {
        MercadoPagoWebhookConfig config = new MercadoPagoWebhookConfig() {
            @Override
            public Optional<String> webhookSecret() {
                return segredo;
            }

            @Override
            public Duration webhookTolerancia() {
                return Duration.ofMinutes(5);
            }
        };
        service = new MercadoPagoWebhookService(pedidos, pedidoService, config, Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    @Test
    void semCabecalhoDeAssinaturaRecusaCom401() {
        DomainException exception = assertThrows(DomainException.class,
                () -> service.processar("ORD-1", null, "req-1"));

        assertEquals(401, exception.getStatus());
        verifyNoInteractions(pedidoService);
    }

    @Test
    void cabecalhoDeAssinaturaEExigidoAntesDeInterpretarOCorpo() {
        assertEquals(401, assertThrows(DomainException.class,
                () -> service.exigirCabecalhoDeAssinatura(null)).getStatus());
        assertEquals(401, assertThrows(DomainException.class,
                () -> service.exigirCabecalhoDeAssinatura("sem-formato")).getStatus());
        assertEquals(401, assertThrows(DomainException.class,
                () -> service.exigirCabecalhoDeAssinatura("ts=1,v1=00")).getStatus());
        segredo = Optional.empty();
        assertEquals(401, assertThrows(DomainException.class,
                () -> service.exigirCabecalhoDeAssinatura("ts=" + TS + ",v1=00")).getStatus());

        segredo = Optional.of(SEGREDO);
        service.exigirCabecalhoDeAssinatura("ts=" + TS + ",v1=00");
    }

    @Test
    void semSegredoConfiguradoFalhaFechado() {
        segredo = Optional.empty();

        assertEquals(401, assertThrows(DomainException.class,
                () -> service.processar("ORD-1", assinatura("ORD-1", "req-1", TS), "req-1")).getStatus());
    }

    @Test
    void assinaturaMalformadaOuIncorretaRecusa() {
        assertEquals(401, assertThrows(DomainException.class,
                () -> service.processar("ORD-1", "lixo", "req-1")).getStatus());
        assertEquals(401, assertThrows(DomainException.class,
                () -> service.processar("ORD-1", "ts=" + TS + ",v1=deadbeef", "req-1")).getStatus());
        verifyNoInteractions(pedidoService);
    }

    @Test
    void assinaturaValidaSincronizaOPedido() {
        PedidoPagamento pedido = PedidoPagamento.criar(UUID.randomUUID(), UUID.randomUUID(),
                Dinheiro.de(BigDecimal.TEN), "x");
        when(pedidos.findByMercadoPagoOrderId("ORD-1")).thenReturn(Optional.of(pedido));

        service.processar("ORD-1", assinatura("ORD-1", "req-1", TS), "req-1");

        verify(pedidoService).sincronizar(pedido.getUuid());
    }

    @Test
    void tsEmSegundosTambemEAceito() {
        PedidoPagamento pedido = PedidoPagamento.criar(UUID.randomUUID(), UUID.randomUUID(),
                Dinheiro.de(BigDecimal.TEN), "x");
        when(pedidos.findByMercadoPagoOrderId("ORD-1")).thenReturn(Optional.of(pedido));

        service.processar("ORD-1", assinatura("ORD-1", "req-1", String.valueOf(AGORA.getEpochSecond())), "req-1");

        verify(pedidoService).sincronizar(pedido.getUuid());
    }

    @Test
    void tsForaDaJanelaDeToleranciaEhRecusadoMesmoComHmacCorreto() {
        String antigo = String.valueOf(AGORA.minus(Duration.ofMinutes(6)).toEpochMilli());
        String futuro = String.valueOf(AGORA.plus(Duration.ofMinutes(6)).toEpochMilli());

        assertEquals(401, assertThrows(DomainException.class,
                () -> service.processar("ORD-1", assinatura("ORD-1", "req-1", antigo), "req-1")).getStatus());
        assertEquals(401, assertThrows(DomainException.class,
                () -> service.processar("ORD-1", assinatura("ORD-1", "req-1", futuro), "req-1")).getStatus());
        verifyNoInteractions(pedidoService, pedidos);
    }

    @Test
    void tsNaoNumericoEhRecusado() {
        assertEquals(401, assertThrows(DomainException.class,
                () -> service.processar("ORD-1", assinatura("ORD-1", "req-1", "abc"), "req-1")).getStatus());
    }

    @Test
    void pedidoDesconhecidoEhReconhecidoSemSincronizar() {
        when(pedidos.findByMercadoPagoOrderId("ORD-9")).thenReturn(Optional.empty());
        when(pedidos.findByExternalReference("ORD-9")).thenReturn(Optional.empty());

        service.processar("ORD-9", assinatura("ORD-9", "req-1", TS), "req-1");

        verify(pedidoService, never()).sincronizar(any());
    }

    @Test
    void semIdentificadorDoPedidoRecusaCom401AntesDeValidarAAssinatura() {
        assertEquals(401, assertThrows(DomainException.class, () -> service.processar(" ", null, null)).getStatus());
        assertEquals(401, assertThrows(DomainException.class,
                () -> service.processar(null, assinatura("x", "r", TS), "r")).getStatus());
        verifyNoInteractions(pedidoService, pedidos);
    }

    private String assinatura(String id, String requestId, String ts) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SEGREDO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String manifesto = "id:" + id + ";request-id:" + requestId + ";ts:" + ts + ";";
            return "ts=" + ts + ",v1=" + HexFormat.of().formatHex(mac.doFinal(manifesto.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
