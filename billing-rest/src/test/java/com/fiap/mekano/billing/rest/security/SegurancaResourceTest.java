package com.fiap.mekano.billing.rest.security;

import com.fiap.mekano.billing.rest.api.support.TokensTeste;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;

/** Autenticação JWT EdDSA e perfis por endpoint (RN-046, SECURITY.md §2.2). */
@QuarkusTest
class SegurancaResourceTest {

    private static final String ORCAMENTOS = "/api/v4/orcamentos";
    private static final String PAGAMENTOS = "/api/v4/pagamentos";
    private static final String CORPO = """
            {"descricao":"Revisão","ordemServicoUuid":"%s","itens":[{"descricao":"Óleo","quantidade":1,"valorUnitario":10.00}]}
            """;

    @BeforeEach
    void semTokenPadrao() {
        // Não usar reset(): ele apagaria a porta de teste que o Quarkus acabou de configurar no RestAssured.
        RestAssured.requestSpecification = null;
    }

    @AfterEach
    void limpar() {
        RestAssured.reset();
    }

    private static String bearer(String sub, String... groups) {
        return "Bearer " + TokensTeste.token(sub, groups);
    }

    @Test
    void semTokenOuComTokenInvalidoRetorna401ComProblemJson() {
        given().contentType(ContentType.JSON).body(CORPO.formatted(UUID.randomUUID()))
                .when().post(ORCAMENTOS)
                .then().statusCode(401)
                .header("WWW-Authenticate", equalTo("Bearer"))
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(401));

        given().header("Authorization", "Bearer abc.def.ghi")
                .when().get(ORCAMENTOS + "/" + UUID.randomUUID())
                .then().statusCode(401);
        given().header("Authorization", "Basic dXNlcjpwYXNz")
                .when().get(ORCAMENTOS + "/" + UUID.randomUUID())
                .then().statusCode(401);

        String expirado = TokensTeste.token("EdDSA", "mekano-api", "mekano-api", "x",
                Instant.now().minusSeconds(3600), Instant.now().minusSeconds(1800), "recepcionista");
        given().header("Authorization", "Bearer " + expirado)
                .when().get(ORCAMENTOS + "/" + UUID.randomUUID())
                .then().statusCode(401);
    }

    @Test
    void perfilSemPermissaoRetorna403() {
        given().header("Authorization", bearer("m", "mecanico"))
                .contentType(ContentType.JSON).body("{\"orcamentoUuid\":\"" + UUID.randomUUID() + "\"}")
                .when().post(PAGAMENTOS)
                .then().statusCode(403)
                .contentType(containsString("application/problem+json"));

        given().header("Authorization", bearer("c", "cliente"))
                .contentType(ContentType.JSON).body(CORPO.formatted(UUID.randomUUID()))
                .when().post(ORCAMENTOS)
                .then().statusCode(403);

        given().header("Authorization", bearer("r", "recepcionista"))
                .when().get("/api/v4/mercado-pago/configuracao")
                .then().statusCode(403);
        given().header("Authorization", bearer("a", "administrador"))
                .when().get("/api/v4/mercado-pago/configuracao")
                .then().statusCode(200);
    }

    @Test
    void recepcaoEServicoCriamOrcamentoEClienteSoVeOSeu() {
        UUID os = UUID.randomUUID();
        String uuid = given().header("Authorization", bearer("r", "recepcionista"))
                .contentType(ContentType.JSON).body(CORPO.formatted(os))
                .when().post(ORCAMENTOS)
                .then().statusCode(201)
                .extract().path("uuid");
        given().header("Authorization", bearer("billing", "service:execution"))
                .contentType(ContentType.JSON).body(CORPO.formatted(UUID.randomUUID()))
                .when().post(ORCAMENTOS)
                .then().statusCode(201);

        // O cliente do orçamento manual vem da OS (CR-010); no gateway fake é determinístico por OS.
        UUID dono = UUID.nameUUIDFromBytes(("cliente-fake:" + os).getBytes(StandardCharsets.UTF_8));
        given().header("Authorization", bearer(dono.toString(), "cliente"))
                .when().get(ORCAMENTOS + "/" + uuid)
                .then().statusCode(200)
                .body("uuid", equalTo(uuid));
        given().header("Authorization", bearer(UUID.randomUUID().toString(), "cliente"))
                .when().get(ORCAMENTOS + "/" + uuid)
                .then().statusCode(403);
        given().header("Authorization", bearer(UUID.randomUUID().toString(), "cliente"))
                .when().post(ORCAMENTOS + "/" + uuid + "/aprovar")
                .then().statusCode(403);
        given().header("Authorization", bearer(dono.toString(), "cliente"))
                .when().post(ORCAMENTOS + "/" + uuid + "/aprovar")
                .then().statusCode(200);
        given().header("Authorization", bearer("m", "mecanico"))
                .when().get(ORCAMENTOS + "/" + uuid)
                .then().statusCode(200);
        given().header("Authorization", bearer(UUID.randomUUID().toString(), "cliente"))
                .when().get("/api/v4/mercado-pago/pedidos?ordemServicoUuid=" + os)
                .then().statusCode(403);
    }

    @Test
    void healthEWebhookNaoExigemJwt() {
        given().when().get("/q/health/live").then().statusCode(200);
        // Webhook: protegido por assinatura, não por JWT; sem assinatura vira 401 do próprio webhook.
        given().contentType(ContentType.JSON).body("{\"data\":{\"id\":\"ORD\"}}")
                .when().post("/api/v4/mercado-pago/webhooks")
                .then().statusCode(401)
                .body("detail", containsString("assinatura"));
    }
}
