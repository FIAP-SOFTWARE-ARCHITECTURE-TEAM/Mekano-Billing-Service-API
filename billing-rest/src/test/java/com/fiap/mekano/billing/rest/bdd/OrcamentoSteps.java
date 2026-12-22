package com.fiap.mekano.billing.rest.bdd;

import com.fiap.mekano.billing.application.service.expiracao.ExpiracaoOrcamentoService;
import io.cucumber.java.Before;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.Então;
import io.cucumber.java.pt.Quando;
import jakarta.inject.Singleton;
import jakarta.inject.Inject;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.fiap.mekano.billing.rest.bdd.Mundo.API;
import static org.assertj.core.api.Assertions.assertThat;

/** Passos de diagnóstico, orçamento, adendo e expiração. */
@Singleton
public class OrcamentoSteps {

    @Inject
    Mundo mundo;

    @Inject
    TestOrdemServicoConsulta servicoDeOs;

    @Inject
    ExpiracaoOrcamentoService expiracao;

    @Before
    public void prepararCenario() {
        mundo.novoCenario();
    }

    @Dado("uma ordem de serviço nova")
    public void ordemNova() {
        mundo.ordemServico = UUID.randomUUID();
    }

    @Dado("uma ordem de serviço que não existe")
    public void ordemInexistente() {
        servicoDeOs.declararInexistente(mundo.ordemServico);
    }

    @Quando("a OS informa pela fila o diagnóstico concluído com 1 serviço de {bigdecimal} e {int} peças de {bigdecimal}")
    public void diagnosticoConcluido(BigDecimal valorServico, int pecas, BigDecimal valorPeca) {
        if (mundo.cliente == null) {
            mundo.cliente = UUID.randomUUID();
        }
        List<Map<String, Object>> itens = new ArrayList<>();
        itens.add(item("SERVICO", "Mão de obra", valorServico));
        for (int i = 1; i <= pecas; i++) {
            itens.add(item("PECA", "Peça " + i, valorPeca));
        }
        mundo.receberDaOs("DiagnosticoFinalizado", Map.of(
                "clienteUuid", mundo.cliente.toString(), "descricao", "Diagnóstico do veículo", "itens", itens));
        guardarOrcamentoMaisRecente();
    }

    @Dado("um orçamento pendente de {bigdecimal} gerado pelo diagnóstico")
    public void orcamentoPendente(BigDecimal valor) {
        BigDecimal peca = new BigDecimal("10.00");
        diagnosticoConcluido(valor.subtract(peca), 1, peca);
        assertThat(mundo.destino).hasToString("CONSUMIDA");
        orcamentoEsta("PENDENTE");
    }

    @Dado("um orçamento aprovado de {bigdecimal}")
    public void orcamentoAprovado(BigDecimal valor) {
        orcamentoPendente(valor);
        aprovar();
        orcamentoEsta("APROVADO");
    }

    @Quando("a fila entrega novamente a mesma mensagem")
    public void reentrega() {
        mundo.entregar(mundo.ultimaMensagem);
    }

    @Então("a mensagem é consumida com sucesso")
    public void consumida() {
        assertThat(mundo.destino).hasToString("CONSUMIDA");
    }

    @Então("a mensagem é enviada à fila de erros")
    public void filaDeErros() {
        assertThat(mundo.destino).hasToString("FILA_DE_ERROS");
    }

    @Quando("a recepção cria manualmente um orçamento de {bigdecimal} para a OS")
    public void criarManual(BigDecimal valor) {
        mundo.resposta = mundo.comoJson("recepcionista").body(Map.of(
                "descricao", "Orçamento manual", "ordemServicoUuid", mundo.ordemServico.toString(),
                "itens", List.of(Map.of("descricao", "Serviço", "quantidade", 1, "valorUnitario", valor))))
                .post(API + "/orcamentos");
        if (mundo.resposta.statusCode() == 201) {
            mundo.orcamento = mundo.resposta.path("uuid");
        }
    }

    @Então("existe um orçamento {string} de {bigdecimal} com {int} itens")
    public void existeOrcamento(String status, BigDecimal valor, int itens) {
        var orcamento = mundo.como("recepcionista").get(API + "/orcamentos/" + mundo.orcamento);
        assertThat(orcamento.statusCode()).isEqualTo(200);
        assertThat(orcamento.jsonPath().getString("status")).isEqualTo(status);
        assertThat(new BigDecimal(orcamento.jsonPath().getString("valorTotal"))).isEqualByComparingTo(valor);
        assertThat(orcamento.jsonPath().getList("itens")).hasSize(itens);
    }

    @Então("o orçamento está {string}")
    public void orcamentoEsta(String status) {
        assertThat(status(mundo.orcamento)).isEqualTo(status);
    }

    @Então("o orçamento original continua {string}")
    public void originalContinua(String status) {
        assertThat(status(mundo.orcamentoOriginal)).isEqualTo(status);
    }

    @Então("a OS tem {int} orçamento(s)")
    public void quantidadeDeOrcamentos(int quantidade) {
        assertThat(mundo.consultar("select uuid from orcamentos where ordem_servico_uuid = ?", mundo.ordemServico))
                .hasSize(quantidade);
    }

    @Quando("o cliente aprova o orçamento")
    public void aprovar() {
        tentarAprovar();
        assertThat(mundo.resposta.statusCode()).isEqualTo(200);
    }

    @Quando("o cliente tenta aprovar o orçamento")
    public void tentarAprovar() {
        mundo.resposta = mundo.como("cliente").post(API + "/orcamentos/" + mundo.orcamento + "/aprovar");
    }

    @Quando("o cliente reprova o orçamento sem informar motivo")
    public void reprovarSemMotivo() {
        mundo.resposta = mundo.como("cliente").post(API + "/orcamentos/" + mundo.orcamento + "/reprovar");
    }

    @Quando("o cliente reprova o orçamento com o motivo {string}")
    public void reprovarComMotivo(String motivo) {
        mundo.resposta = mundo.comoJson("cliente").body(Map.of("motivo", motivo))
                .post(API + "/orcamentos/" + mundo.orcamento + "/reprovar");
    }

    @Quando("o mecânico emite um adendo de {bigdecimal}")
    public void emitirAdendo(BigDecimal valor) {
        pedirAdendo("mecanico", valor);
        assertThat(mundo.resposta.statusCode()).isEqualTo(201);
        mundo.orcamentoOriginal = mundo.orcamento;
        mundo.orcamento = mundo.resposta.path("uuid");
    }

    @Quando("o cliente tenta emitir um adendo de {bigdecimal}")
    public void clienteEmiteAdendo(BigDecimal valor) {
        pedirAdendo("cliente", valor);
    }

    @Quando("passam {int} horas sem aprovação e a rotina de expiração roda")
    public void passamHoras(int horas) {
        mundo.atualizar("update orcamentos set criado_em = criado_em - make_interval(hours => ?), "
                + "expira_em = expira_em - make_interval(hours => ?) where uuid = ?",
                horas, horas, UUID.fromString(mundo.orcamento));
        int rodadas = 0;
        while (expiracao.expirarVencidos() > 0 && rodadas++ < 100) {
            // o job expira em lotes
        }
    }

    @Quando("a OS pede pela fila que o orçamento seja refeito")
    public void refazer() {
        mundo.receberDaOs("RefazerOrcamentoSolicitado",
                Map.of("orcamentoUuid", mundo.orcamento, "tipo", "INICIAL"));
    }

    @Quando("a OS pede pela fila que o adendo seja refeito")
    public void refazerAdendo() {
        mundo.receberDaOs("RefazerOrcamentoSolicitado",
                Map.of("orcamentoUuid", mundo.orcamento, "tipo", "ADENDO"));
    }

    private void pedirAdendo(String perfil, BigDecimal valor) {
        Map<String, Object> peca = item("PECA", "Disco de freio", valor);
        mundo.resposta = mundo.comoJson(perfil).body(Map.of("descricao", "Adendo", "itens", List.of(peca)))
                .post(API + "/orcamentos/" + mundo.orcamento + "/adendos");
    }

    private String status(String orcamentoUuid) {
        return mundo.consultar("select status from orcamentos where uuid = ?", UUID.fromString(orcamentoUuid))
                .get(0);
    }

    private void guardarOrcamentoMaisRecente() {
        var uuids = mundo.consultar("select uuid from orcamentos where ordem_servico_uuid = ? order by id desc",
                mundo.ordemServico);
        if (!uuids.isEmpty() && "CONSUMIDA".equals(mundo.destino.name())) {
            mundo.orcamento = uuids.get(0);
        }
    }

    private static Map<String, Object> item(String tipo, String descricao, BigDecimal valor) {
        return Map.of("referenciaUuid", UUID.randomUUID().toString(), "tipo", tipo, "descricao", descricao,
                "quantidade", 1, "valorUnitario", valor);
    }
}
