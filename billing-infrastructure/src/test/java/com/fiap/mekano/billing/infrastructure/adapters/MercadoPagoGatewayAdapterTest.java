package com.fiap.mekano.billing.infrastructure.adapters;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.exception.MercadoPagoException;
import com.fiap.mekano.billing.domain.gateway.CriarPedidoQrCommand;
import com.fiap.mekano.billing.domain.gateway.PedidoMercadoPago;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.infrastructure.mercadopago.MercadoPagoConfig;
import com.fiap.mekano.billing.infrastructure.mercadopago.MercadoPagoGatewayAdapter;
import com.fiap.mekano.billing.infrastructure.mercadopago.client.MercadoPagoOrdersRestClient;
import com.fiap.mekano.billing.infrastructure.mercadopago.client.MercadoPagoPosRestClient;
import com.fiap.mekano.billing.infrastructure.mercadopago.dto.MercadoPagoOrderRequest;
import com.fiap.mekano.billing.infrastructure.mercadopago.dto.MercadoPagoOrderResponse;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@QuarkusTest
@ExtendWith(MockitoExtension.class)
class MercadoPagoGatewayAdapterTest {

    @Mock
    MercadoPagoOrdersRestClient orders;

    @Mock
    MercadoPagoPosRestClient pos;

    @Mock
    MercadoPagoConfig config;

    MercadoPagoGatewayAdapter adapter;

    @BeforeEach
    void setUp() {
        lenient().when(config.accessToken()).thenReturn(Optional.of("TOKEN-DE-TESTE"));
        lenient().when(config.userId()).thenReturn(Optional.of("123"));
        lenient().when(config.externalPosId()).thenReturn(Optional.of("POS-1"));
        adapter = new MercadoPagoGatewayAdapter(orders, pos, config);
    }

    @Test
    void criaPedidoQrComIdempotenciaEExpiracaoEmMinutos() {
        when(orders.criar(eq("Bearer TOKEN-DE-TESTE"), eq("idem-1"), any(MercadoPagoOrderRequest.class)))
                .thenReturn(new MercadoPagoOrderResponse("ORD-1", "created", "created", "ref", BigDecimal.TEN,
                        new MercadoPagoOrderResponse.TypeResponse("QR-DATA")));

        PedidoMercadoPago pedido = adapter.criarPedidoQr(new CriarPedidoQrCommand(Dinheiro.de(BigDecimal.TEN),
                "d".repeat(200), "ref", "idem-1", LocalDateTime.now(ZoneOffset.UTC).plusMinutes(30).plusSeconds(30)));

        assertEquals("ORD-1", pedido.orderId());
        assertEquals("QR-DATA", pedido.qrData());
        ArgumentCaptor<MercadoPagoOrderRequest> request = ArgumentCaptor.forClass(MercadoPagoOrderRequest.class);
        verify(orders).criar(any(), any(), request.capture());
        assertTrue(new ObjectMapper().valueToTree(request.getValue()).toString().contains("POS-1"));
        assertEquals("PT30M", request.getValue().expirationTime());
    }

    @Test
    void expiracaoJaVencidaEEnviadaComoUmMinuto() {
        when(orders.criar(any(), any(), any())).thenReturn(new MercadoPagoOrderResponse("ORD-1", "created",
                "created", "ref", BigDecimal.TEN, null));

        adapter.criarPedidoQr(new CriarPedidoQrCommand(Dinheiro.de(BigDecimal.TEN), "d", "ref", "idem",
                LocalDateTime.now(ZoneOffset.UTC).minusMinutes(5)));

        ArgumentCaptor<MercadoPagoOrderRequest> request = ArgumentCaptor.forClass(MercadoPagoOrderRequest.class);
        verify(orders).criar(any(), any(), request.capture());
        assertEquals("PT1M", request.getValue().expirationTime());
    }

    @Test
    void criarSemPosConfiguradoOuRespostaSemIdFalha() {
        when(config.externalPosId()).thenReturn(Optional.empty());
        CriarPedidoQrCommand command = new CriarPedidoQrCommand(Dinheiro.de(BigDecimal.TEN), "d", "ref", "idem",
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(30).plusSeconds(30));
        assertThrows(MercadoPagoException.class, () -> adapter.criarPedidoQr(command));

        when(config.externalPosId()).thenReturn(Optional.of("POS-1"));
        when(orders.criar(any(), any(), any())).thenReturn(new MercadoPagoOrderResponse(null, null, null, null,
                null, null));
        assertThrows(MercadoPagoException.class, () -> adapter.criarPedidoQr(command));
    }

    @Test
    void semAccessTokenNenhumaChamadaEFeita() {
        when(config.accessToken()).thenReturn(Optional.empty());

        assertThrows(MercadoPagoException.class, () -> adapter.consultarPedido("ORD-1"));
        assertThrows(MercadoPagoException.class, () -> adapter.cancelarPedido("ORD-1"));
        assertThrows(MercadoPagoException.class, () -> adapter.estornarPedido("ORD-1"));
    }

    @Test
    void consultaCancelaEEstornaChamandoOGateway() {
        when(orders.consultar("Bearer TOKEN-DE-TESTE", "ORD-1")).thenReturn(new MercadoPagoOrderResponse("ORD-1",
                "processed", "accredited", null, null, null));

        PedidoMercadoPago pedido = adapter.consultarPedido("ORD-1");
        adapter.cancelarPedido("ORD-1");
        adapter.estornarPedido("ORD-1");

        assertEquals("processed", pedido.status());
        assertEquals(null, pedido.qrData());
        verify(orders).cancelar("Bearer TOKEN-DE-TESTE", "ORD-1");
        verify(orders).estornar("Bearer TOKEN-DE-TESTE", "MEKANO_REFUND_ORD-1", "ORD-1");
    }

    @Test
    void falhasDoGatewayViramMercadoPagoExceptionComStatusHttp() {
        when(orders.consultar(any(), eq("ORD-1"))).thenThrow(new WebApplicationException(
                Response.status(500).entity("erro interno").build()));
        MercadoPagoException http = assertThrows(MercadoPagoException.class, () -> adapter.consultarPedido("ORD-1"));
        assertTrue(http.getMessage().contains("HTTP 500"));

        when(orders.cancelar(any(), eq("ORD-2"))).thenThrow(new ProcessingException("timeout"));
        assertTrue(assertThrows(MercadoPagoException.class, () -> adapter.cancelarPedido("ORD-2"))
                .getMessage().contains("timeout"));

        when(orders.estornar(any(), any(), eq("ORD-3"))).thenThrow(new WebApplicationException(
                Response.status(404).build()));
        assertThrows(MercadoPagoException.class, () -> adapter.estornarPedido("ORD-3"));
    }

    @Test
    void listaPosELojasComFiltrosNormalizados() throws Exception {
        Map<String, Object> json = Map.of("data", List.of());
        when(pos.listarPos("Bearer TOKEN-DE-TESTE", "POS-1", null)).thenReturn(json);
        when(pos.listarLojas("Bearer TOKEN-DE-TESTE", "123", null)).thenReturn(null);

        assertEquals(json, adapter.listarPos(" POS-1 ", " "));
        assertEquals(Map.of(), adapter.listarLojas(null));
        verify(pos).listarLojas(any(), eq("123"), isNull());

        when(config.userId()).thenReturn(Optional.empty());
        assertThrows(MercadoPagoException.class, () -> adapter.listarLojas(null));

        when(pos.listarPos(any(), any(), any())).thenThrow(new ProcessingException("fora"));
        assertThrows(MercadoPagoException.class, () -> adapter.listarPos(null, null));
        when(config.userId()).thenReturn(Optional.of("123"));
        when(pos.listarLojas(any(), any(), any())).thenThrow(new ProcessingException("fora"));
        assertThrows(MercadoPagoException.class, () -> adapter.listarLojas(null));
    }

    @Test
    void simulacaoSegueAConfiguracao() {
        when(config.permitirSimulacao()).thenReturn(true, false);

        assertTrue(adapter.permiteSimulacao());
        assertFalse(adapter.permiteSimulacao());
    }
}
