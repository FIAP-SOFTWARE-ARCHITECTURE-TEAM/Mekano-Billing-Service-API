package com.fiap.mekano.billing.rest.bdd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.application.service.evento.ProcessadorEventosOs;
import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort;
import com.fiap.mekano.billing.application.service.outbox.OutboxRelayService;
import com.fiap.mekano.billing.infrastructure.messaging.SqsEventoPublisher;
import com.fiap.mekano.billing.rest.api.support.TokensTeste;
import com.fiap.mekano.billing.rest.messaging.FilaOsSimulada;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Singleton;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;

/** Estado do cenário em execução e acesso à aplicação: REST, fila de entrada, outbox e banco. */
@Singleton
public class Mundo {

    static final String API = "/api/v4";

    @Inject
    DataSource dataSource;

    @Inject
    ObjectMapper json;

    @Inject
    ProcessadorEventosOs processador;

    @Inject
    AlertaFalhaPort alerta;

    @Inject
    OutboxRelayPort outbox;

    @Inject
    Clock clock;

    UUID ordemServico;
    UUID cliente;
    String orcamento;
    String orcamentoOriginal;
    String pedido;
    String pagamentoManual;
    String ultimaMensagem;
    FilaOsSimulada.Destino destino;
    Response resposta;
    private final List<JsonNode> publicados = new ArrayList<>();

    void novoCenario() {
        ordemServico = UUID.randomUUID();
        cliente = null;
        orcamento = null;
        orcamentoOriginal = null;
        pedido = null;
        pagamentoManual = null;
        ultimaMensagem = null;
        destino = null;
        resposta = null;
        publicados.clear();
    }

    /** Requisição anônima contra a aplicação em teste. */
    RequestSpecification http() {
        int porta = ConfigProvider.getConfig().getOptionalValue("quarkus.http.test-port", Integer.class).orElse(8081);
        return given().baseUri("http://localhost").port(porta);
    }

    RequestSpecification como(String perfil) {
        String sujeito = "cliente".equals(perfil) && cliente != null
                ? cliente.toString() : UUID.randomUUID().toString();
        return http().header("Authorization", "Bearer " + TokensTeste.token(sujeito, perfil));
    }

    RequestSpecification comoJson(String perfil) {
        return como(perfil).contentType(ContentType.JSON);
    }

    /** Publica na fila de entrada um evento da OS e guarda o destino dado pelo consumidor. */
    void receberDaOs(String tipo, Map<String, Object> campos) {
        var envelope = json.createObjectNode();
        envelope.put("eventId", UUID.randomUUID().toString());
        envelope.put("eventType", tipo);
        envelope.put("osUuid", ordemServico.toString());
        campos.forEach((nome, valor) -> envelope.set(nome, json.valueToTree(valor)));
        entregar(envelope.toString());
    }

    void entregar(String mensagem) {
        ultimaMensagem = mensagem;
        destino = FilaOsSimulada.entregar(processador, alerta, mensagem);
    }

    /**
     * Roda o relay real do outbox com o publicador SQS real (cliente SQS simulado) e devolve os eventos da OS do
     * cenário já publicados, no formato enviado à fila {@code os-inbound.fifo}.
     */
    List<JsonNode> eventosPublicados(String tipo) {
        SqsClient sqs = mock(SqsClient.class);
        var relay = new OutboxRelayService(outbox, new SqsEventoPublisher(sqs, "https://sqs/os-inbound.fifo"),
                alerta, clock);
        int rodadas = 0;
        while (QuarkusTransaction.requiringNew().call(relay::publicarPendentes) > 0 && rodadas++ < 100) {
            // o relay publica em lotes; segue até esvaziar o outbox
        }
        mockingDetails(sqs).getInvocations().stream()
                .map(chamada -> (SendMessageRequest) chamada.getArguments()[0])
                .filter(envio -> ordemServico.toString().equals(envio.messageGroupId()))
                .forEach(envio -> publicados.add(ler(envio.messageBody())));
        return publicados.stream().filter(evento -> tipo.equals(evento.path("eventType").asText())).toList();
    }

    private JsonNode ler(String corpo) {
        try {
            return json.readTree(corpo);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** Primeira coluna de cada linha da consulta. */
    List<String> consultar(String sql, Object... parametros) {
        try (Connection conexao = dataSource.getConnection();
             PreparedStatement comando = preparar(conexao, sql, parametros);
             ResultSet resultado = comando.executeQuery()) {
            List<String> linhas = new ArrayList<>();
            while (resultado.next()) {
                linhas.add(resultado.getString(1));
            }
            return linhas;
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }

    void atualizar(String sql, Object... parametros) {
        try (Connection conexao = dataSource.getConnection();
             PreparedStatement comando = preparar(conexao, sql, parametros)) {
            comando.executeUpdate();
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static PreparedStatement preparar(Connection conexao, String sql, Object... parametros)
            throws java.sql.SQLException {
        PreparedStatement comando = conexao.prepareStatement(sql);
        for (int i = 0; i < parametros.length; i++) {
            comando.setObject(i + 1, parametros[i]);
        }
        return comando;
    }
}
