package com.fiap.mekano.billing.rest.api;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import jakarta.transaction.RollbackException;
import jakarta.transaction.TransactionManager;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.fiap.mekano.billing.application.service.orcamento.CreateOrcamentoCommand;
import com.fiap.mekano.billing.application.service.orcamento.OrcamentoService;
import com.fiap.mekano.billing.application.service.pagamento.PagamentoService;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

@QuarkusTest
class BillingResourceTest {

    private static final String ORCAMENTOS = "/api/v4/orcamentos";
    private static final String PAGAMENTOS = "/api/v4/pagamentos";

    @Inject
    DataSource dataSource;

    @Inject
    OrcamentoService orcamentoService;

    @Inject
    PagamentoService pagamentoService;

    @Inject
    PagamentoRepositoryPort pagamentoRepository;

    @Inject
    TransactionManager transactionManager;

    @Test
    void criaBuscaAprovaPublicamenteEPermiteReplayIdempotente() {
        String uuid = criarOrcamento(null);

        given().when().get(ORCAMENTOS + "/" + uuid)
                .then().statusCode(200)
                .body("uuid", equalTo(uuid))
                .body("itens[0].subtotal", equalTo(49.98f))
                .body("valorTotal", equalTo(49.98f));

        given().when().post(ORCAMENTOS + "/" + uuid + "/aprovar")
                .then().statusCode(200).body("status", equalTo("APROVADO"));
        given().when().post(ORCAMENTOS + "/" + uuid + "/aprovar")
                .then().statusCode(200).body("status", equalTo("APROVADO"));
    }

    @Test
    void validacaoDeEntradaRetornaProblemDetails() {
        given().contentType(ContentType.JSON)
                .body("""
                        {"descricao":"", "itens":[{"descricao":"", "quantidade":0, "valorUnitario":-2}]}
                        """)
                .when().post(ORCAMENTOS)
                .then().statusCode(400)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(400))
                .body("title", equalTo("Requisicao invalida"));
    }

    @Test
    void rejeitaValoresForaDaPrecisaoEOverflowDoTotalSemErroInterno() {
        given().contentType(ContentType.JSON)
                .body("""
                        {"descricao":"Precisao excedida", "itens":[
                          {"descricao":"Item", "quantidade":1, "valorUnitario":100000000000000000.00}
                        ]}
                        """)
                .when().post(ORCAMENTOS)
                .then().statusCode(400)
                .contentType(containsString("application/problem+json"));

        given().contentType(ContentType.JSON)
                .body("""
                        {"descricao":"Total excedido", "itens":[
                          {"descricao":"Item", "quantidade":2, "valorUnitario":99999999999999999.99}
                        ]}
                        """)
                .when().post(ORCAMENTOS)
                .then().statusCode(422)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(422));

        given().contentType(ContentType.JSON)
                .body("""
                        {"descricao":"Soma excedida", "itens":[
                          {"descricao":"Limite", "quantidade":1, "valorUnitario":99999999999999999.99},
                          {"descricao":"Excedente", "quantidade":1, "valorUnitario":0.01}
                        ]}
                        """)
                .when().post(ORCAMENTOS)
                .then().statusCode(422)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(422));
    }

    @Test
    void consultaInexistenteETransicaoDeOrcamentoVencidoRetornamErrosDeDominio() throws Exception {
        given().when().get(ORCAMENTOS + "/" + UUID.randomUUID())
                .then().statusCode(404)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(404));

        String uuid = criarOrcamento(UUID.randomUUID());
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "update orcamentos set expira_em = current_timestamp - interval '1 minute' where uuid = ?")) {
            statement.setObject(1, UUID.fromString(uuid));
            statement.executeUpdate();
        }

        given().when().post(ORCAMENTOS + "/" + uuid + "/aprovar")
                .then().statusCode(422)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(422));
    }

    @Test
    void pagamentosExigemPapelFinanceiroEComIdentidadeAutenticadaPersistemComOutbox() throws Exception {
        given().when().get(PAGAMENTOS + "/" + UUID.randomUUID())
                .then().statusCode(401);

        String orcamentoUuid = criarOrcamento(null);
        given().contentType(ContentType.JSON)
                .body("""
                        {"orcamentoUuid":"%s"}
                        """.formatted(orcamentoUuid))
                .when().post(PAGAMENTOS)
                .then().statusCode(401);
    }

    @Test
    @TestSecurity(user = "billing-test", roles = {"financeiro"}, authorizationEnabled = true)
    void iniciaConsultaConfirmaEReexecutaPagamentoIdempotentemente() throws Exception {
        String orcamentoUuid = criarOrcamento(null);
        given().when().post(ORCAMENTOS + "/" + orcamentoUuid + "/aprovar")
                .then().statusCode(200);

        String pagamentoUuid = given().contentType(ContentType.JSON)
                .body("""
                        {"orcamentoUuid":"%s"}
                        """.formatted(orcamentoUuid))
                .when().post(PAGAMENTOS)
                .then().statusCode(201)
                .header("Location", containsString(PAGAMENTOS))
                .body("status", equalTo("AGUARDANDO_PAGAMENTO"))
                .body("uuid", notNullValue())
                .extract().path("uuid");

        given().when().get(PAGAMENTOS + "/" + pagamentoUuid)
                .then().statusCode(200)
                .body("orcamentoUuid", equalTo(orcamentoUuid));

        String confirmacao = """
                {"referenciaExterna":"manual-ref-1"}
                """;
        given().contentType(ContentType.JSON).body(confirmacao)
                .when().post(PAGAMENTOS + "/" + pagamentoUuid + "/confirmar")
                .then().statusCode(200).body("status", equalTo("CONFIRMADO"));
        given().contentType(ContentType.JSON).body(confirmacao)
                .when().post(PAGAMENTOS + "/" + pagamentoUuid + "/confirmar")
                .then().statusCode(200).body("status", equalTo("CONFIRMADO"));

        given().contentType(ContentType.JSON)
                .body("""
                        {"referenciaExterna":"manual-ref-2"}
                        """)
                .when().post(PAGAMENTOS + "/" + pagamentoUuid + "/confirmar")
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"));

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select count(*) from outbox_events where aggregate_uuid = ?")) {
            statement.setObject(1, UUID.fromString(pagamentoUuid));
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                org.junit.jupiter.api.Assertions.assertEquals(1L, result.getLong(1));
            }
        }
    }

    @Test
    @TestSecurity(user = "billing-test", roles = {"user"}, authorizationEnabled = true)
    void pagamentoEhNegadoParaIdentidadeSemPapelFinanceiro() {
        String orcamentoUuid = criarOrcamento(null);
        given().when().get(PAGAMENTOS + "/" + UUID.randomUUID())
                .then().statusCode(403);
        given().contentType(ContentType.JSON)
                .body("""
                        {"orcamentoUuid":"%s"}
                        """.formatted(orcamentoUuid))
                .when().post(PAGAMENTOS)
                .then().statusCode(403);
        given().contentType(ContentType.JSON)
                .body("""
                        {"referenciaExterna":"manual-ref"}
                        """)
                .when().post(PAGAMENTOS + "/" + UUID.randomUUID() + "/confirmar")
                .then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "billing-test", roles = {"admin"}, authorizationEnabled = true)
    void papelAdminTambemPodeAcessarLeituraFinanceira() {
        given().when().get(PAGAMENTOS + "/" + UUID.randomUUID())
                .then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "billing-test", roles = {"financeiro"}, authorizationEnabled = true)
    void confirmarRejeitaBodyNuloOuAusenteComBadRequest() {
        String confirmar = PAGAMENTOS + "/" + UUID.randomUUID() + "/confirmar";
        given().contentType(ContentType.JSON).body("null")
                .when().post(confirmar)
                .then().statusCode(400);
        given().contentType(ContentType.JSON)
                .when().post(confirmar)
                .then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "billing-test", roles = {"financeiro"}, authorizationEnabled = true)
    void iniciarPagamentoParaOrcamentoPendenteRetorna409() {
        String orcamentoUuid = criarOrcamento(null);
        given().contentType(ContentType.JSON)
                .body("""
                        {"orcamentoUuid":"%s"}
                        """.formatted(orcamentoUuid))
                .when().post(PAGAMENTOS)
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(409));
    }

    @Test
    void rollbackDaTransacaoDesfazConfirmacaoEEventoOutbox() throws Exception {
        var orcamento = orcamentoService.criar(new CreateOrcamentoCommand(
                "Teste transacional", List.of(new ItemOrcamento(
                "Serviço", new Quantidade(1), new Dinheiro(new BigDecimal("80.00")))), null));
        orcamentoService.aprovar(orcamento.getUuid());
        Pagamento pagamento = pagamentoService.iniciar(orcamento.getUuid());

        transactionManager.begin();
        pagamentoService.confirmar(pagamento.getUuid(), "manual-ref-rollback");
        transactionManager.setRollbackOnly();
        assertThatThrownBy(transactionManager::commit).isInstanceOf(RollbackException.class);

        assertThat(pagamentoRepository.findByUuid(pagamento.getUuid()).orElseThrow().getStatus())
                .isEqualTo(StatusPagamento.AGUARDANDO_PAGAMENTO);
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select count(*) from outbox_events where aggregate_uuid = ?")) {
            statement.setObject(1, pagamento.getUuid());
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                assertThat(result.getLong(1)).isZero();
            }
        }
    }

    @Test
    void locksTransacionaisSerializamInicioEConfirmacaoConcorrentes() throws Exception {
        var orcamento = orcamentoService.criar(new CreateOrcamentoCommand(
                "Pagamento concorrente", List.of(new ItemOrcamento(
                "Serviço", new Quantidade(1), new Dinheiro(new BigDecimal("80.00")))), null));
        orcamentoService.aprovar(orcamento.getUuid());

        List<Pagamento> iniciados = executarConcorrentemente(
                6, () -> pagamentoService.iniciar(orcamento.getUuid()));
        UUID pagamentoUuid = iniciados.get(0).getUuid();
        assertThat(iniciados).extracting(Pagamento::getUuid).containsOnly(pagamentoUuid);

        List<Pagamento> confirmados = executarConcorrentemente(
                6, () -> pagamentoService.confirmar(pagamentoUuid, "manual-concorrente"));
        assertThat(confirmados)
                .extracting(Pagamento::getStatus)
                .containsOnly(StatusPagamento.CONFIRMADO);

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select count(*) from outbox_events where aggregate_uuid = ?")) {
            statement.setObject(1, pagamentoUuid);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                assertThat(result.getLong(1)).isEqualTo(1L);
            }
        }
    }

    private <T> List<T> executarConcorrentemente(int quantidade, Callable<T> operacao) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(quantidade);
        CountDownLatch prontos = new CountDownLatch(quantidade);
        CountDownLatch inicio = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < quantidade; i++) {
                futures.add(executor.submit(() -> {
                    prontos.countDown();
                    if (!inicio.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("barreira concorrente expirou");
                    }
                    return operacao.call();
                }));
            }
            assertThat(prontos.await(10, TimeUnit.SECONDS)).isTrue();
            inicio.countDown();

            List<T> resultados = new ArrayList<>();
            for (Future<T> future : futures) {
                resultados.add(future.get(20, TimeUnit.SECONDS));
            }
            return resultados;
        } finally {
            executor.shutdownNow();
        }
    }

    private String criarOrcamento(UUID ordemServicoUuid) {
        String json = """
                {
                  "descricao":"Servico de freios",
                  "ordemServicoUuid":%s,
                  "itens":[{"descricao":"Pastilhas", "quantidade":2, "valorUnitario":24.99}]
                }
                """.formatted(ordemServicoUuid == null ? "null" : "\"" + ordemServicoUuid + "\"");
        return given().contentType(ContentType.JSON)
                .body(json)
                .when().post(ORCAMENTOS)
                .then().statusCode(201)
                .header("Location", containsString(ORCAMENTOS))
                .body("uuid", notNullValue())
                .extract().path("uuid");
    }
}
