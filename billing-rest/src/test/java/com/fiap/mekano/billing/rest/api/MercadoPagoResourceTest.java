package com.fiap.mekano.billing.rest.api;

import com.fiap.mekano.billing.rest.api.support.TestMercadoPagoGateway;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;

@QuarkusTest
class MercadoPagoResourceTest {

    @org.junit.jupiter.api.BeforeEach
    void autenticar() {
        com.fiap.mekano.billing.rest.api.support.TokensTeste.autenticarComoEquipeECliente();
    }

    @org.junit.jupiter.api.AfterEach
    void limparAutenticacao() {
        io.restassured.RestAssured.reset();
    }

    private static final String ORCAMENTOS = "/api/v4/orcamentos";
    private static final String PEDIDOS = "/api/v4/mercado-pago/pedidos";
    private static final String WEBHOOKS = "/api/v4/mercado-pago/webhooks";
    private static final String MERCADO_PAGO = "/api/v4/mercado-pago";

    @Inject
    DataSource dataSource;

    @Inject
    TestMercadoPagoGateway gateway;

    @Test
    void criaPedidoQrGeraPngSimulaPagamentoEProssegueIdempotente() throws Exception {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamentoAprovado(ordemServicoUuid);

        String pedidoUuid = given().contentType(ContentType.JSON)
                .body("""
                        {"ordemServicoUuid":"%s","orcamentoUuid":"%s"}
                        """.formatted(ordemServicoUuid, orcamentoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(201)
                .header("Location", containsString(PEDIDOS))
                .body("ordemServicoUuid", equalTo(ordemServicoUuid.toString()))
                .body("orcamentoUuid", equalTo(orcamentoUuid))
                .body("tipo", equalTo("qr"))
                .body("modo", equalTo("dynamic"))
                .body("status", equalTo("AGUARDANDO_PAGAMENTO"))
                .body("mercadoPagoOrderId", notNullValue())
                .body("qrData", notNullValue())
                .body("podeTentarNovamente", equalTo(false))
                .extract().path("uuid");

        given().contentType(ContentType.JSON)
                .body("""
                        {"ordemServicoUuid":"%s","orcamentoUuid":"%s"}
                        """.formatted(ordemServicoUuid, orcamentoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(200)
                .body("uuid", equalTo(pedidoUuid));

        given().when().get(PEDIDOS + "/" + pedidoUuid)
                .then().statusCode(200)
                .body("status", equalTo("AGUARDANDO_PAGAMENTO"));

        given().when().get(PEDIDOS + "?ordemServicoUuid=" + ordemServicoUuid)
                .then().statusCode(200)
                .body("$", hasSize(1))
                .body("[0].uuid", equalTo(pedidoUuid));

        byte[] png = given().when().get(PEDIDOS + "/" + pedidoUuid + "/qrcode.png?size=256")
                .then().statusCode(200)
                .contentType("image/png")
                .extract().asByteArray();
        assertThat(png).hasSizeGreaterThan(100);
        assertThat(png[0]).isEqualTo((byte) 0x89);
        assertThat(new String(png, 1, 3)).isEqualTo("PNG");

        given().when().post(PEDIDOS + "/" + pedidoUuid + "/simular-pagamento")
                .then().statusCode(200)
                .body("status", equalTo("PAGO"))
                .body("pagoEm", notNullValue());
        given().when().post(PEDIDOS + "/" + pedidoUuid + "/simular-pagamento")
                .then().statusCode(200)
                .body("status", equalTo("PAGO"));

        assertThat(contarOutbox(UUID.fromString(orcamentoUuid))).isEqualTo(1L);
        assertThat(ordemServicoDoOutbox(UUID.fromString(orcamentoUuid)))
                .isEqualTo(ordemServicoUuid.toString());
    }

    @Test
    void webhookSincronizaPagamentoProcessadoEEhIdempotente() throws Exception {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamentoAprovado(ordemServicoUuid);

        String orderId = given().contentType(ContentType.JSON)
                .body("""
                        {"ordemServicoUuid":"%s","orcamentoUuid":"%s"}
                        """.formatted(ordemServicoUuid, orcamentoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(201)
                .extract().path("mercadoPagoOrderId");
        String pedidoUuid = given().when().get(PEDIDOS + "?ordemServicoUuid=" + ordemServicoUuid)
                .then().statusCode(200)
                .extract().path("[0].uuid");

        gateway.marcarComoPago(orderId);
        String payload = """
                {"type":"order","action":"order.processed","data":{"id":"%s"}}
                """.formatted(orderId);

        given().contentType(ContentType.JSON).body(payload)
                .header("x-request-id", "req-1").header("x-signature", assinar(orderId))
                .when().post(WEBHOOKS)
                .then().statusCode(200)
                .body("status", equalTo("ok"));
        given().when().get(PEDIDOS + "/" + pedidoUuid)
                .then().statusCode(200)
                .body("status", equalTo("PAGO"));

        given().contentType(ContentType.JSON).body(payload)
                .header("x-request-id", "req-1").header("x-signature", assinar(orderId))
                .when().post(WEBHOOKS)
                .then().statusCode(200);

        assertThat(contarOutbox(UUID.fromString(orcamentoUuid))).isEqualTo(1L);
    }

    @Test
    void webhookDeEstornoDePedidoPagoRegistraEstornoUmaVezEReenvioEhIdempotente() throws Exception {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamentoAprovado(ordemServicoUuid);
        String orderId = given().contentType(ContentType.JSON)
                .body("""
                        {"ordemServicoUuid":"%s","orcamentoUuid":"%s"}
                        """.formatted(ordemServicoUuid, orcamentoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(201)
                .extract().path("mercadoPagoOrderId");
        String pedidoUuid = given().when().get(PEDIDOS + "?ordemServicoUuid=" + ordemServicoUuid)
                .then().statusCode(200).extract().path("[0].uuid");
        gateway.marcarComoPago(orderId);
        enviarWebhook(orderId).then().statusCode(200);
        given().when().get(PEDIDOS + "/" + pedidoUuid).then().body("status", equalTo("PAGO"));

        gateway.marcarComoEstornadoNoGateway(orderId);
        enviarWebhook(orderId).then().statusCode(200).body("status", equalTo("ok"));
        given().when().get(PEDIDOS + "/" + pedidoUuid).then().body("status", equalTo("ESTORNADO"));
        assertThat(contarOutbox(UUID.fromString(orcamentoUuid), "PagamentoEstornado")).isEqualTo(1L);

        enviarWebhook(orderId).then().statusCode(200);
        assertThat(contarOutbox(UUID.fromString(orcamentoUuid), "PagamentoEstornado")).isEqualTo(1L);
        assertThat(contarOutbox(UUID.fromString(orcamentoUuid))).isEqualTo(1L);
    }

    @Test
    void webhookDeEstornoDePedidoNaoPagoEhIgnoradoSemErro() throws Exception {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamentoAprovado(ordemServicoUuid);
        String orderId = given().contentType(ContentType.JSON)
                .body("""
                        {"ordemServicoUuid":"%s","orcamentoUuid":"%s"}
                        """.formatted(ordemServicoUuid, orcamentoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(201)
                .extract().path("mercadoPagoOrderId");
        String pedidoUuid = given().when().get(PEDIDOS + "?ordemServicoUuid=" + ordemServicoUuid)
                .then().statusCode(200).extract().path("[0].uuid");

        gateway.marcarComoEstornadoNoGateway(orderId);
        enviarWebhook(orderId).then().statusCode(200).body("status", equalTo("ok"));

        given().when().get(PEDIDOS + "/" + pedidoUuid).then().body("status", equalTo("AGUARDANDO_PAGAMENTO"));
        assertThat(contarOutbox(UUID.fromString(orcamentoUuid), "PagamentoEstornado")).isZero();
    }

    private io.restassured.response.Response enviarWebhook(String orderId) {
        return given().contentType(ContentType.JSON)
                .body("""
                        {"type":"order","action":"order.refunded","data":{"id":"%s"}}
                        """.formatted(orderId))
                .header("x-request-id", "req-1").header("x-signature", assinar(orderId))
                .when().post(WEBHOOKS);
    }

    private long contarOutbox(UUID aggregateUuid, String tipo) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select count(*) from outbox_events where event_type = ? and aggregate_uuid = ?")) {
            statement.setString(1, tipo);
            statement.setObject(2, aggregateUuid);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    @Test
    void webhookComCorpoInvalidoSoRetornaBadRequestComAssinaturaPresente() {
        // sem assinatura o corpo nem é lido: 401 vem antes do 400
        given().contentType(ContentType.JSON).body("{invalido")
                .when().post(WEBHOOKS)
                .then().statusCode(401)
                .contentType(containsString("application/problem+json"));

        given().contentType(ContentType.JSON).body("{invalido")
                .header("x-request-id", "req-1").header("x-signature", assinar("x"))
                .when().post(WEBHOOKS)
                .then().statusCode(400)
                .contentType(containsString("application/problem+json"));
    }

    @Test
    void consultaConfiguracaoSomenteLeitura() {
        given().when().get(MERCADO_PAGO + "/configuracao")
                .then().statusCode(200)
                .body("gateway", equalTo("fake"))
                .body("simulacaoPermitida", equalTo(true));
    }

    @Test
    void listaPosComFiltrosOpcionais() {
        given().when().get(MERCADO_PAGO + "/pos")
                .then().statusCode(200)
                .body("data", notNullValue());

        given().when().get(MERCADO_PAGO + "/pos?external_id=POS-TESTE")
                .then().statusCode(200)
                .body(containsString("POS-TESTE"));

        given().when().get(MERCADO_PAGO + "/pos?external_store_id=LOJA-TESTE")
                .then().statusCode(200)
                .body(containsString("LOJA-TESTE"));
    }

    @Test
    void listaLojasComFiltroOpcional() {
        given().when().get(MERCADO_PAGO + "/lojas")
                .then().statusCode(200)
                .body("results", notNullValue());

        given().when().get(MERCADO_PAGO + "/lojas?external_id=LOJA-TESTE")
                .then().statusCode(200)
                .body(containsString("LOJA-TESTE"));
    }

    @Test
    void expoeDocumentacaoOpenApiComSemanticaDosIdentificadores() {
        given().when().get("/q/openapi")
                .then().statusCode(200)
                .body(containsString("UUID interno do pedido de pagamento no Billing"))
                .body(containsString("UUID da Ordem de Serviço (OS) no serviço de OS"))
                .body(containsString("Reprocessa a criação do pedido no Mercado Pago"));
    }

    @Test
    void criaPedidoInformandoApenasOrcamento() {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamentoAprovado(ordemServicoUuid);

        given().contentType(ContentType.JSON)
                .body("""
                        {"orcamentoUuid":"%s"}
                        """.formatted(orcamentoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(201)
                .body("orcamentoUuid", equalTo(orcamentoUuid))
                .body("ordemServicoUuid", equalTo(ordemServicoUuid.toString()))
                .body("status", equalTo("AGUARDANDO_PAGAMENTO"));
    }

    @Test
    void criaPedidoInformandoApenasOrdemServico() {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamentoAprovado(ordemServicoUuid);

        given().contentType(ContentType.JSON)
                .body("""
                        {"ordemServicoUuid":"%s"}
                        """.formatted(ordemServicoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(201)
                .body("orcamentoUuid", equalTo(orcamentoUuid))
                .body("ordemServicoUuid", equalTo(ordemServicoUuid.toString()));
    }

    @Test
    void qrCodeIndisponivelRetorna409() {
        String orcamentoUuid = criarOrcamentoAprovado(UUID.randomUUID());
        String pedidoUuid;
        gateway.falharCriacao(true);
        try {
            pedidoUuid = given().contentType(ContentType.JSON)
                    .body("""
                            {"orcamentoUuid":"%s"}
                            """.formatted(orcamentoUuid))
                    .when().post(PEDIDOS)
                    .then().statusCode(201)
                    .body("status", equalTo("FALHA"))
                    .extract().path("uuid");
        } finally {
            gateway.falharCriacao(false);
        }

        given().when().get(PEDIDOS + "/" + pedidoUuid + "/qrcode.png")
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"));
    }

    @Test
    void rejeitaPedidoSemOrcamentoNemOrdemServico() {
        given().contentType(ContentType.JSON)
                .body("{}")
                .when().post(PEDIDOS)
                .then().statusCode(400)
                .contentType(containsString("application/problem+json"));
    }

    @Test
    void rejeitaPedidoComOrdemServicoDivergenteDoOrcamento() {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamentoAprovado(ordemServicoUuid);

        given().contentType(ContentType.JSON)
                .body("""
                        {"ordemServicoUuid":"%s","orcamentoUuid":"%s"}
                        """.formatted(UUID.randomUUID(), orcamentoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"));
    }

    @Test
    void rejeitaPedidoParaOrcamentoNaoAprovado() {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamento(ordemServicoUuid);

        given().contentType(ContentType.JSON)
                .body("""
                        {"ordemServicoUuid":"%s","orcamentoUuid":"%s"}
                        """.formatted(ordemServicoUuid, orcamentoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"));
    }

    private String criarOrcamentoAprovado(UUID ordemServicoUuid) {
        String uuid = criarOrcamento(ordemServicoUuid);
        given().when().post(ORCAMENTOS + "/" + uuid + "/aprovar")
                .then().statusCode(200);
        return uuid;
    }

    private String criarOrcamento(UUID ordemServicoUuid) {
        return given().contentType(ContentType.JSON)
                .body("""
                        {
                          "descricao":"Serviço Mercado Pago",
                          "ordemServicoUuid":"%s",
                          "itens":[{"descricao":"Mão de obra","quantidade":1,"valorUnitario":150.00}]
                        }
                        """.formatted(ordemServicoUuid))
                .when().post(ORCAMENTOS)
                .then().statusCode(201)
                .extract().path("uuid");
    }

    private long contarOutbox(UUID aggregateUuid) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select count(*) from outbox_events where event_type = 'PagamentoConfirmado' and aggregate_uuid = ?")) {
            statement.setObject(1, aggregateUuid);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    private String ordemServicoDoOutbox(UUID aggregateUuid) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select payload ->> 'osUuid' from outbox_events where event_type = 'PagamentoConfirmado' and aggregate_uuid = ?")) {
            statement.setObject(1, aggregateUuid);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getString(1);
            }
        }
    }

    @Test
    void webhookSemAssinaturaOuComAssinaturaIncorretaRetorna401() {
        String payload = """
                {"type":"order","action":"order.processed","data":{"id":"ORD-QUALQUER"}}
                """;

        given().contentType(ContentType.JSON).body(payload)
                .when().post(WEBHOOKS)
                .then().statusCode(401)
                .contentType(containsString("application/problem+json"));
        given().contentType(ContentType.JSON).body(payload)
                .header("x-request-id", "req-1").header("x-signature", "ts=1,v1=00")
                .when().post(WEBHOOKS)
                .then().statusCode(401);
    }

    @Test
    void webhookSemIdentificadorDoPedidoRetorna401EComTsAntigoRetorna401() {
        given().contentType(ContentType.JSON).body("{\"type\":\"order\"}")
                .header("x-request-id", "req-1").header("x-signature", assinar("x"))
                .when().post(WEBHOOKS)
                .then().statusCode(401);

        String antigo = String.valueOf(System.currentTimeMillis() - 3_600_000L);
        given().contentType(ContentType.JSON).body("{\"data\":{\"id\":\"ORD-1\"}}")
                .header("x-request-id", "req-1").header("x-signature", assinarComTs("ORD-1", antigo))
                .when().post(WEBHOOKS)
                .then().statusCode(401);
    }

    @Test
    void simularPagamentoRetorna403QuandoOGatewayNaoPermite() {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamentoAprovado(ordemServicoUuid);
        String pedidoUuid = given().contentType(ContentType.JSON)
                .body("""
                        {"orcamentoUuid":"%s"}
                        """.formatted(orcamentoUuid))
                .when().post(PEDIDOS)
                .then().statusCode(201)
                .extract().path("uuid");

        gateway.permitirSimulacao(false);
        try {
            given().when().post(PEDIDOS + "/" + pedidoUuid + "/simular-pagamento")
                    .then().statusCode(403);
        } finally {
            gateway.permitirSimulacao(true);
        }
    }

    @Test
    void pagamentoConfirmadoPublicaEntregaLiberadaVerdadeiraSoQuandoTudoEstaPago() throws Exception {
        UUID ordemServicoUuid = UUID.randomUUID();
        String orcamentoUuid = criarOrcamentoAprovado(ordemServicoUuid);
        String adendoUuid = given().contentType(ContentType.JSON)
                .body("""
                        {"descricao":"Adendo","itens":[{"referenciaUuid":"7b0c1f3e-0000-4000-8000-000000000001","tipo":"PECA","descricao":"Disco","quantidade":1,"valorUnitario":90.00}]}
                        """)
                .when().post(ORCAMENTOS + "/" + orcamentoUuid + "/adendos")
                .then().statusCode(201)
                .body("tipo", equalTo("ADENDO"))
                .body("orcamentoOrigemUuid", equalTo(orcamentoUuid))
                .extract().path("uuid");
        given().when().post(ORCAMENTOS + "/" + adendoUuid + "/aprovar").then().statusCode(200);

        String pedidoOriginal = given().contentType(ContentType.JSON)
                .body("""
                        {"orcamentoUuid":"%s"}
                        """.formatted(orcamentoUuid))
                .when().post(PEDIDOS).then().statusCode(201).extract().path("uuid");
        given().when().post(PEDIDOS + "/" + pedidoOriginal + "/simular-pagamento").then().statusCode(200);
        assertThat(entregaLiberada(UUID.fromString(orcamentoUuid))).isEqualTo("false");

        String pedidoAdendo = given().contentType(ContentType.JSON)
                .body("""
                        {"orcamentoUuid":"%s"}
                        """.formatted(adendoUuid))
                .when().post(PEDIDOS).then().statusCode(201).extract().path("uuid");
        given().when().post(PEDIDOS + "/" + pedidoAdendo + "/simular-pagamento").then().statusCode(200);
        assertThat(entregaLiberada(UUID.fromString(adendoUuid))).isEqualTo("true");
    }

    private String entregaLiberada(UUID orcamentoUuid) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select payload ->> 'entregaLiberada' from outbox_events "
                             + "where event_type = 'PagamentoConfirmado' and aggregate_uuid = ?")) {
            statement.setObject(1, orcamentoUuid);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getString(1);
            }
        }
    }

    private String assinar(String orderId) {
        return assinarComTs(orderId, String.valueOf(System.currentTimeMillis()));
    }

    private String assinarComTs(String orderId, String ts) {
        try {
            String manifesto = "id:" + orderId + ";request-id:req-1;ts:" + ts + ";";
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    "segredo-de-teste".getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
            return "ts=" + ts + ",v1=" + java.util.HexFormat.of().formatHex(
                    mac.doFinal(manifesto.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
