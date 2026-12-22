package com.fiap.mekano.billing.infrastructure.adapters;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.exception.ServicoIndisponivelException;
import com.fiap.mekano.billing.domain.gateway.CriarPedidoQrCommand;
import com.fiap.mekano.billing.domain.exception.MercadoPagoException;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort.EventoPendente;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.infrastructure.evolution.EvolutionApiAdapter;
import com.fiap.mekano.billing.infrastructure.evolution.EvolutionRestClient;
import com.fiap.mekano.billing.infrastructure.evolution.FakeEvolutionApi;
import com.fiap.mekano.billing.infrastructure.mercadopago.FakeMercadoPagoGateway;
import com.fiap.mekano.billing.infrastructure.messaging.LogEventoPublisher;
import com.fiap.mekano.billing.infrastructure.messaging.SqsEventoPublisher;
import com.fiap.mekano.billing.infrastructure.observability.AlertaFalhaMicrometer;
import com.fiap.mekano.billing.infrastructure.os.FakeOrdemServicoConsulta;
import com.fiap.mekano.billing.infrastructure.os.OrdemServicoConsultaAdapter;
import com.fiap.mekano.billing.infrastructure.os.OrdemServicoRestClient;
import com.fiap.mekano.billing.infrastructure.registry.FakeClienteContato;
import com.fiap.mekano.billing.infrastructure.registry.RegistryClienteContatoAdapter;
import com.fiap.mekano.billing.infrastructure.registry.RegistryClienteRestClient;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@QuarkusTest
@ExtendWith(MockitoExtension.class)
class AdaptersExternosTest {

    @Mock
    SqsClient sqs;

    @Mock
    EvolutionRestClient evolution;

    @Mock
    RegistryClienteRestClient registry;

    @Mock
    OrdemServicoRestClient ordemServico;

    @Test
    void sqsPublicaNaFilaFifoComGrupoPelaOsEDedupPeloEventId() {
        UUID os = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        new SqsEventoPublisher(sqs, "https://sqs/fila.fifo")
                .publicar(new EventoPendente(eventId, "OrcamentoGerado", os, "{\"a\":1}", 0));

        ArgumentCaptor<SendMessageRequest> request = ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqs).sendMessage(request.capture());
        assertEquals(os.toString(), request.getValue().messageGroupId());
        assertEquals(eventId.toString(), request.getValue().messageDeduplicationId());
        assertEquals("{\"a\":1}", request.getValue().messageBody());
        assertEquals("OrcamentoGerado", request.getValue().messageAttributes().get("eventType").stringValue());
    }

    @Test
    void sqsRecusaEventoSemOs() {
        assertThrows(IllegalStateException.class, () -> new SqsEventoPublisher(sqs, "u")
                .publicar(new EventoPendente(UUID.randomUUID(), "OrcamentoGerado", null, "{}", 0)));
    }

    @Test
    void publicadorLocalSoRegistraLog() {
        new LogEventoPublisher().publicar(new EventoPendente(UUID.randomUUID(), "X", UUID.randomUUID(), "{}", 0));
    }

    @Test
    void evolutionEnviaTextoComApikeyEInstancia() {
        new EvolutionApiAdapter(evolution, "CHAVE", "mekano").enviarTexto("5511999990001", "olá");

        verify(evolution).enviarTexto("CHAVE", "mekano", new EvolutionRestClient.TextoRequest("5511999990001", "olá"));
        new FakeEvolutionApi().enviarTexto("5511999990001", "olá");
    }

    @Test
    void registryDevolveOTelefoneOuVazio() throws Exception {
        UUID cliente = UUID.randomUUID();
        ObjectMapper mapper = new ObjectMapper();
        RegistryClienteContatoAdapter adapter = new RegistryClienteContatoAdapter(registry, () -> "TOKEN");
        when(registry.buscar("Bearer TOKEN", cliente.toString())).thenReturn(mapper.readTree("{\"telefone\":\"11987654321\"}"));
        assertEquals("11987654321", adapter.buscarTelefone(cliente).orElseThrow());

        when(registry.buscar("Bearer TOKEN", cliente.toString())).thenReturn(mapper.readTree("{\"telefone\":\" \"}"));
        assertTrue(adapter.buscarTelefone(cliente).isEmpty());
        when(registry.buscar("Bearer TOKEN", cliente.toString())).thenReturn(mapper.readTree("{}"));
        assertTrue(adapter.buscarTelefone(cliente).isEmpty());
        when(registry.buscar("Bearer TOKEN", cliente.toString())).thenReturn(null);
        assertTrue(adapter.buscarTelefone(cliente).isEmpty());
        assertEquals("11999990001", new FakeClienteContato().buscarTelefone(cliente).orElseThrow());
    }

    /** Token que muda a cada invalidação, para provar a renovação e uma única nova tentativa. */
    private static final class TokenRotativo implements com.fiap.mekano.billing.infrastructure.auth.ServiceTokenProvider {
        int geracao = 1;
        int invalidacoes = 0;

        @Override
        public String token() {
            return "TOKEN-" + geracao;
        }

        @Override
        public void invalidar() {
            invalidacoes++;
            geracao++;
        }
    }

    @Test
    void respostaDe401InvalidaOTokenETentaUmaUnicaVezNaOsENoRegistry() throws Exception {
        UUID os = UUID.randomUUID();
        UUID cliente = UUID.randomUUID();
        ObjectMapper mapper = new ObjectMapper();

        TokenRotativo tokenOs = new TokenRotativo();
        OrdemServicoConsultaAdapter adapterOs = new OrdemServicoConsultaAdapter(ordemServico, tokenOs);
        doThrow(new WebApplicationException(Response.status(401).build())).when(ordemServico)
                .consultar("Bearer TOKEN-1", os.toString());
        when(ordemServico.consultar("Bearer TOKEN-2", os.toString()))
                .thenReturn(mapper.readTree("{\"clienteUuid\":\"" + cliente + "\"}"));
        assertEquals(cliente, adapterOs.consultar(os).orElseThrow().clienteUuid());
        assertEquals(1, tokenOs.invalidacoes);

        UUID osRecusada = UUID.randomUUID();
        TokenRotativo tokenRecusado = new TokenRotativo();
        doThrow(new WebApplicationException(Response.status(401).build())).when(ordemServico)
                .consultar(org.mockito.ArgumentMatchers.startsWith("Bearer TOKEN-"), org.mockito.ArgumentMatchers.eq(osRecusada.toString()));
        assertThrows(ServicoIndisponivelException.class,
                () -> new OrdemServicoConsultaAdapter(ordemServico, tokenRecusado).consultar(osRecusada));
        assertEquals(1, tokenRecusado.invalidacoes);

        TokenRotativo tokenRegistry = new TokenRotativo();
        RegistryClienteContatoAdapter adapterRegistry = new RegistryClienteContatoAdapter(registry, tokenRegistry);
        doThrow(new WebApplicationException(Response.status(401).build())).when(registry)
                .buscar("Bearer TOKEN-1", cliente.toString());
        when(registry.buscar("Bearer TOKEN-2", cliente.toString()))
                .thenReturn(mapper.readTree("{\"telefone\":\"11987654321\"}"));
        assertEquals("11987654321", adapterRegistry.buscarTelefone(cliente).orElseThrow());
        assertEquals(1, tokenRegistry.invalidacoes);
    }

    @Test
    void osDevolveOClienteQuando200InexistenteQuando404EIndisponivelNosDemaisCasos() throws Exception {
        UUID os = UUID.randomUUID();
        UUID cliente = UUID.randomUUID();
        OrdemServicoConsultaAdapter adapter = new OrdemServicoConsultaAdapter(ordemServico, () -> "TOKEN");
        when(ordemServico.consultar("Bearer TOKEN", os.toString())).thenReturn(
                new ObjectMapper().readTree("{\"uuid\":\"" + os + "\",\"clienteUuid\":\"" + cliente + "\"}"));
        assertTrue(adapter.existe(os));
        assertEquals(cliente, adapter.consultar(os).orElseThrow().clienteUuid());

        UUID semCliente = UUID.randomUUID();
        when(ordemServico.consultar("Bearer TOKEN", semCliente.toString()))
                .thenReturn(new ObjectMapper().readTree("{\"clienteUuid\":\"invalido\"}"));
        assertEquals(null, adapter.consultar(semCliente).orElseThrow().clienteUuid());
        UUID corpoVazio = UUID.randomUUID();
        when(ordemServico.consultar("Bearer TOKEN", corpoVazio.toString())).thenReturn(null);
        assertEquals(null, adapter.consultar(corpoVazio).orElseThrow().clienteUuid());

        UUID inexistente = UUID.randomUUID();
        doThrow(new WebApplicationException(Response.status(404).build())).when(ordemServico)
                .consultar("Bearer TOKEN", inexistente.toString());
        assertFalse(adapter.existe(inexistente));

        UUID outra = UUID.randomUUID();
        doThrow(new WebApplicationException(Response.status(500).build())).when(ordemServico)
                .consultar("Bearer TOKEN", outra.toString());
        assertThrows(ServicoIndisponivelException.class, () -> adapter.existe(outra));

        UUID terceira = UUID.randomUUID();
        doThrow(new ProcessingException("sem rede")).when(ordemServico)
                .consultar("Bearer TOKEN", terceira.toString());
        assertThrows(ServicoIndisponivelException.class, () -> adapter.existe(terceira));

        var fake = new FakeOrdemServicoConsulta().consultar(os).orElseThrow();
        assertEquals(os, fake.ordemServicoUuid());
        assertEquals(fake.clienteUuid(), new FakeOrdemServicoConsulta().consultar(os).orElseThrow().clienteUuid());
    }


    @Test
    void metricasDeAlertaIncrementamContadores() {
        SimpleMeterRegistry registro = new SimpleMeterRegistry();
        AlertaFalhaMicrometer alerta = new AlertaFalhaMicrometer(registro);

        alerta.falhaDefinitivaAviso("OrcamentoGerado");
        alerta.falhaDefinitivaOutbox("PagamentoConfirmado");
        alerta.mensagemInvalida("json ilegível");
        alerta.estornoManualPendente(UUID.randomUUID().toString());

        assertEquals(1.0, registro.counter("billing_aviso_falha_definitiva_total", "tipo", "OrcamentoGerado").count());
        assertEquals(1.0, registro.counter("billing_outbox_falha_definitiva_total", "evento", "PagamentoConfirmado").count());
        assertEquals(1.0, registro.counter("billing_mensagem_invalida_total").count());
        assertEquals(1.0, registro.counter("billing_estorno_manual_pendente_total").count());
    }

    @Test
    void gatewayFakeDoMercadoPagoCobreOCicloCompleto() {
        FakeMercadoPagoGateway fake = new FakeMercadoPagoGateway();
        var pedido = fake.criarPedidoQr(new CriarPedidoQrCommand(Dinheiro.de(BigDecimal.TEN), "d", "ref", "idem",
                LocalDateTime.now().plusMinutes(10)));

        assertEquals("created", fake.consultarPedido(pedido.orderId()).status());
        fake.marcarComoPago(pedido.orderId());
        assertEquals("processed", fake.consultarPedido(pedido.orderId()).status());
        fake.estornarPedido(pedido.orderId());
        assertEquals("refunded", fake.consultarPedido(pedido.orderId()).status());
        fake.estornarPedido("ESTORNADO-SEM-CADASTRO");
        fake.cancelarPedido(pedido.orderId());
        assertEquals("canceled", fake.consultarPedido(pedido.orderId()).status());
        assertThrows(MercadoPagoException.class, () -> fake.consultarPedido("NAO-EXISTE"));
        assertTrue(fake.permiteSimulacao());
        assertTrue(fake.listarPos(null, null).toString().contains("POS-FAKE"));
        assertTrue(fake.listarPos("P", "L").toString().contains("external_store_id=L"));
        assertTrue(fake.listarLojas(null).toString().contains("LOJA-FAKE"));
        assertTrue(fake.listarLojas("L1").toString().contains("external_id=L1"));
    }
}
