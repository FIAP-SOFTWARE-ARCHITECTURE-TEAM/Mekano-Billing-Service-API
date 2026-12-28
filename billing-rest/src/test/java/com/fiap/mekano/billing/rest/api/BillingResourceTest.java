package com.fiap.mekano.billing.rest.api;

import io.quarkus.test.junit.QuarkusTest;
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

    @org.junit.jupiter.api.BeforeEach
    void autenticar() {
        com.fiap.mekano.billing.rest.api.support.TokensTeste.autenticarComoEquipeECliente();
    }

    @org.junit.jupiter.api.AfterEach
    void limparAutenticacao() {
        io.restassured.RestAssured.reset();
    }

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
                .then().statusCode(400)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(400));

        given().contentType(ContentType.JSON)
                .body("""
                        {"descricao":"Soma excedida", "itens":[
                          {"descricao":"Limite", "quantidade":1, "valorUnitario":99999999999999999.99},
                          {"descricao":"Excedente", "quantidade":1, "valorUnitario":0.01}
                        ]}
                        """)
                .when().post(ORCAMENTOS)
                .then().statusCode(400)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(400));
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
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"))
                .body("status", equalTo(409));
    }

    @Test
    void fluxoCompletoDePagamentoFuncionaSemCredenciaisERegistraOutbox() throws Exception {
        String orcamentoUuid = criarOrcamento(UUID.randomUUID());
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
                     "select count(*) from outbox_events where event_type = 'PagamentoConfirmado' and aggregate_uuid = ?")) {
            statement.setObject(1, UUID.fromString(orcamentoUuid));
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                org.junit.jupiter.api.Assertions.assertEquals(1L, result.getLong(1));
            }
        }
    }

    @Test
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
    void iniciarPagamentoParaOrcamentoPendenteRetorna409() {
        String orcamentoUuid = criarOrcamento(UUID.randomUUID());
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
                "Serviço", new Quantidade(1), new Dinheiro(new BigDecimal("80.00")))), UUID.randomUUID()));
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
                     "select count(*) from outbox_events where event_type = 'PagamentoConfirmado' and aggregate_uuid = ?")) {
            statement.setObject(1, orcamento.getUuid());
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
                "Serviço", new Quantidade(1), new Dinheiro(new BigDecimal("80.00")))), UUID.randomUUID()));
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
                     "select count(*) from outbox_events where event_type = 'PagamentoConfirmado' and aggregate_uuid = ?")) {
            statement.setObject(1, orcamento.getUuid());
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

    @Test
    void orcamentoDaOsGanhaPrazoDe72HorasEUmSegundoVigenteRetorna409() {
        UUID os = UUID.randomUUID();
        criarOrcamento(os);

        given().contentType(ContentType.JSON)
                .body("""
                        {"descricao":"Outro","ordemServicoUuid":"%s",
                         "itens":[{"descricao":"X","quantidade":1,"valorUnitario":10.00}]}
                        """.formatted(os))
                .when().post(ORCAMENTOS)
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"));
    }

    @Test
    void valorUnitarioZeroOuNegativoRetorna400() {
        for (String valor : new String[]{"0", "0.00", "-5.00"}) {
            given().contentType(ContentType.JSON)
                    .body("""
                            {"descricao":"Valor inválido",
                             "itens":[{"descricao":"X","quantidade":1,"valorUnitario":%s}]}
                            """.formatted(valor))
                    .when().post(ORCAMENTOS)
                    .then().statusCode(400);
        }
    }

    @Test
    void reprovarAceitaMotivoOpcionalEResponde200ComReplayIdempotente() {
        String comMotivo = criarOrcamento(UUID.randomUUID());
        given().contentType(ContentType.JSON).body("{\"motivo\":\"Muito caro\"}")
                .when().post(ORCAMENTOS + "/" + comMotivo + "/reprovar")
                .then().statusCode(200)
                .body("status", equalTo("REPROVADO"))
                .body("motivoReprovacao", equalTo("Muito caro"));
        given().when().post(ORCAMENTOS + "/" + comMotivo + "/reprovar")
                .then().statusCode(200).body("status", equalTo("REPROVADO"));

        String semMotivo = criarOrcamento(UUID.randomUUID());
        given().when().post(ORCAMENTOS + "/" + semMotivo + "/reprovar")
                .then().statusCode(200).body("status", equalTo("REPROVADO"));
        given().when().post(ORCAMENTOS + "/" + semMotivo + "/aprovar")
                .then().statusCode(409);
    }

    // Contrato Billing -> OS: a OS lê estes campos de cada item do adendo (ItemOs.paraAdendo).
    @Test
    void orcamentoGeradoDoAdendoPublicaReferenciaETipoPorItem() throws Exception {
        UUID os = UUID.randomUUID();
        String original = criarOrcamento(os);
        given().when().post(ORCAMENTOS + "/" + original + "/aprovar").then().statusCode(200);
        UUID peca = UUID.randomUUID();
        UUID servico = UUID.randomUUID();

        String adendo = given().contentType(ContentType.JSON)
                .body("""
                        {"descricao":"Adendo","itens":[
                          {"referenciaUuid":"%s","tipo":"PECA","descricao":"Disco","quantidade":2,"valorUnitario":120.00},
                          {"referenciaUuid":"%s","tipo":"SERVICO","descricao":"Troca","quantidade":1,"valorUnitario":80.00}]}
                        """.formatted(peca, servico))
                .when().post(ORCAMENTOS + "/" + original + "/adendos")
                .then().statusCode(201)
                .extract().path("uuid");

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select payload::text from outbox_events "
                             + "where event_type = 'OrcamentoGerado' and aggregate_uuid = ?")) {
            statement.setObject(1, UUID.fromString(adendo));
            try (ResultSet result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                var payload = io.restassured.path.json.JsonPath.from(result.getString(1));
                assertThat(payload.getString("osUuid")).isEqualTo(os.toString());
                assertThat(payload.getString("orcamentoUuid")).isEqualTo(adendo);
                assertThat(payload.getString("tipo")).isEqualTo("ADENDO");
                assertThat(payload.getList("itens.referenciaUuid", String.class))
                        .containsExactly(peca.toString(), servico.toString());
                assertThat(payload.getList("itens.tipo", String.class)).containsExactly("PECA", "SERVICO");
                assertThat(payload.getList("itens.descricao", String.class)).containsExactly("Disco", "Troca");
                assertThat(payload.getList("itens.quantidade", Integer.class)).containsExactly(2, 1);
                assertThat(payload.getFloat("itens[0].valorUnitario")).isEqualTo(120.00f);
            }
        }
    }

    @Test
    void adendoSemReferenciaOuTipoRetorna400() {
        String original = criarOrcamento(UUID.randomUUID());
        given().when().post(ORCAMENTOS + "/" + original + "/aprovar").then().statusCode(200);

        for (String campos : List.of(
                "\"tipo\":\"PECA\",",
                "\"referenciaUuid\":\"7b0c1f3e-0000-4000-8000-000000000001\",",
                "\"referenciaUuid\":\"7b0c1f3e-0000-4000-8000-000000000001\",\"tipo\":\"OUTRO\",")) {
            given().contentType(ContentType.JSON)
                    .body("{\"descricao\":\"Adendo\",\"itens\":[{" + campos
                            + "\"descricao\":\"Disco\",\"quantidade\":1,\"valorUnitario\":10.00}]}")
                    .when().post(ORCAMENTOS + "/" + original + "/adendos")
                    .then().statusCode(400);
        }
    }

    @Test
    void adendoExigeOriginalAprovadoEEmiteSoItensNovos() {
        String original = criarOrcamento(UUID.randomUUID());
        String corpo = """
                {"descricao":"Adendo","itens":[{"referenciaUuid":"7b0c1f3e-0000-4000-8000-000000000001","tipo":"PECA","descricao":"Disco","quantidade":1,"valorUnitario":120.00}]}
                """;

        given().contentType(ContentType.JSON).body(corpo)
                .when().post(ORCAMENTOS + "/" + original + "/adendos")
                .then().statusCode(409)
                .contentType(containsString("application/problem+json"));

        given().when().post(ORCAMENTOS + "/" + original + "/aprovar").then().statusCode(200);
        given().contentType(ContentType.JSON).body(corpo)
                .when().post(ORCAMENTOS + "/" + original + "/adendos")
                .then().statusCode(201)
                .header("Location", containsString(ORCAMENTOS))
                .body("tipo", equalTo("ADENDO"))
                .body("status", equalTo("PENDENTE"))
                .body("orcamentoOrigemUuid", equalTo(original))
                .body("valorTotal", equalTo(120.00f));

        given().contentType(ContentType.JSON).body(corpo)
                .when().post(ORCAMENTOS + "/" + UUID.randomUUID() + "/adendos")
                .then().statusCode(404);
    }
}
