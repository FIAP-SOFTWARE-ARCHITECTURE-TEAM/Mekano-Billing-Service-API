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

        assertThat(contarOutbox(UUID.fromString(pedidoUuid))).isEqualTo(1L);
        assertThat(ordemServicoDoOutbox(UUID.fromString(pedidoUuid)))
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
                .when().post(WEBHOOKS)
                .then().statusCode(200)
                .body("status", equalTo("ok"));
        given().when().get(PEDIDOS + "/" + pedidoUuid)
                .then().statusCode(200)
                .body("status", equalTo("PAGO"));

        given().contentType(ContentType.JSON).body(payload)
                .when().post(WEBHOOKS)
                .then().statusCode(200);

        assertThat(contarOutbox(UUID.fromString(pedidoUuid))).isEqualTo(1L);
    }

    @Test
    void webhookComCorpoInvalidoRetornaBadRequest() {
        given().contentType(ContentType.JSON).body("{invalido")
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
    void rejeitaPedidoSemOrcamentoNemOrdemServico() {
        given().contentType(ContentType.JSON)
                .body("{}")
                .when().post(PEDIDOS)
                .then().statusCode(422)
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
                     "select count(*) from outbox_events where aggregate_uuid = ?")) {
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
                     "select payload ->> 'ordemServicoUuid' from outbox_events where aggregate_uuid = ?")) {
            statement.setObject(1, aggregateUuid);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getString(1);
            }
        }
    }
}
