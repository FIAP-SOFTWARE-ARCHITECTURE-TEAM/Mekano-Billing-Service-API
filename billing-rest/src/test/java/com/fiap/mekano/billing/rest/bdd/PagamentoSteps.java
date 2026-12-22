package com.fiap.mekano.billing.rest.bdd;

import com.fiap.mekano.billing.rest.api.support.TestMercadoPagoGateway;
import io.cucumber.java.After;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.Então;
import io.cucumber.java.pt.Quando;
import jakarta.inject.Singleton;
import jakarta.inject.Inject;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import static com.fiap.mekano.billing.rest.bdd.Mundo.API;
import static org.assertj.core.api.Assertions.assertThat;

/** Passos de cobrança (Mercado Pago simulado), webhook assinado e pagamento manual. */
@Singleton
public class PagamentoSteps {

    private static final String PEDIDOS = API + "/mercado-pago/pedidos";
    private static final String SEGREDO_WEBHOOK = "segredo-de-teste";

    @Inject
    Mundo mundo;

    @Inject
    TestMercadoPagoGateway mercadoPago;

    @Inject
    OrcamentoSteps orcamentos;

    @After
    public void restaurarMercadoPago() {
        mercadoPago.falharCriacao(false);
    }

    @Dado("o Mercado Pago está indisponível")
    public void indisponivel() {
        mercadoPago.falharCriacao(true);
    }

    @Quando("o Mercado Pago volta a responder")
    public void voltaAResponder() {
        mercadoPago.falharCriacao(false);
    }

    @Quando("a recepção gera a cobrança com QR Code")
    public void gerarCobranca() {
        mundo.resposta = mundo.comoJson("recepcionista").body(Map.of("orcamentoUuid", mundo.orcamento)).post(PEDIDOS);
        assertThat(mundo.resposta.statusCode()).isIn(200, 201);
        mundo.pedido = mundo.resposta.path("uuid");
    }

    @Quando("a recepção gera a cobrança do orçamento original")
    public void gerarCobrancaDoOriginal() {
        mundo.orcamento = mundo.orcamentoOriginal;
        gerarCobranca();
    }

    @Quando("a recepção tenta novamente a cobrança")
    public void tentarNovamente() {
        mundo.resposta = mundo.como("recepcionista").post(PEDIDOS + "/" + mundo.pedido + "/tentar-novamente");
    }

    @Quando("a OS informa pela fila que foi finalizada")
    public void osFinalizada() {
        mundo.receberDaOs("OSFinalizada", Map.of());
        guardarPedidoDaOs();
    }

    @Quando("a OS informa pela fila que foi cancelada")
    public void osCancelada() {
        mundo.receberDaOs("OSCancelada", Map.of());
        orcamentos.consumida();
    }

    @Então("o pedido de pagamento está {string}")
    public void pedidoEsta(String status) {
        if (mundo.pedido == null) {
            guardarPedidoDaOs();
        }
        assertThat(pedido().getString("status")).isEqualTo(status);
    }

    @Então("o pedido tem QR Code do Mercado Pago de {bigdecimal}")
    public void temQrCode(BigDecimal valor) {
        assertThat(pedido().getString("qrData")).isNotBlank();
        assertThat(pedido().getString("mercadoPagoOrderId")).isNotBlank();
        assertThat(new BigDecimal(mundo.consultar("select valor from pedidos_pagamento where uuid = ?",
                UUID.fromString(mundo.pedido)).get(0))).isEqualByComparingTo(valor);
        var png = mundo.como("recepcionista").get(PEDIDOS + "/" + mundo.pedido + "/qrcode.png");
        assertThat(png.statusCode()).isEqualTo(200);
        assertThat(png.contentType()).isEqualTo("image/png");
    }

    @Quando("o Mercado Pago notifica por webhook o pagamento {string}")
    public void notificar(String situacao) {
        String orderId = pedido().getString("mercadoPagoOrderId");
        switch (situacao) {
            case "aprovado" -> mercadoPago.marcarComoPago(orderId);
            case "recusado" -> mercadoPago.marcarComoRecusado(orderId);
            case "expirado" -> mercadoPago.marcarComoExpirado(orderId);
            case "em análise" -> mercadoPago.marcarComoEmAnalise(orderId);
            case "estornado" -> mercadoPago.marcarComoEstornadoNoGateway(orderId);
            default -> throw new IllegalArgumentException("situação desconhecida: " + situacao);
        }
        enviarWebhook(orderId, assinar(orderId, System.currentTimeMillis()));
    }

    @Quando("chega um webhook de pagamento aprovado sem assinatura")
    public void webhookSemAssinatura() {
        String orderId = pedido().getString("mercadoPagoOrderId");
        mercadoPago.marcarComoPago(orderId);
        enviarWebhook(orderId, null);
    }

    @Quando("chega um webhook de pagamento aprovado com assinatura inválida")
    public void webhookAssinaturaInvalida() {
        String orderId = pedido().getString("mercadoPagoOrderId");
        mercadoPago.marcarComoPago(orderId);
        enviarWebhook(orderId, "ts=" + System.currentTimeMillis() + ",v1=00");
    }

    @Quando("chega um webhook de pagamento aprovado com assinatura antiga")
    public void webhookAssinaturaAntiga() {
        String orderId = pedido().getString("mercadoPagoOrderId");
        mercadoPago.marcarComoPago(orderId);
        enviarWebhook(orderId, assinar(orderId, System.currentTimeMillis() - 3_600_000L));
    }

    @Quando("a recepção registra o pagamento manual")
    public void pagamentoManual() {
        iniciarPagamentoManual();
        assertThat(mundo.resposta.statusCode()).isIn(200, 201);
        mundo.pagamentoManual = mundo.resposta.path("uuid");
        mundo.resposta = mundo.comoJson("recepcionista").body(Map.of("referenciaExterna", "CAIXA-" + UUID.randomUUID()))
                .post(API + "/pagamentos/" + mundo.pagamentoManual + "/confirmar");
        assertThat(mundo.resposta.statusCode()).isEqualTo(200);
    }

    @Quando("a recepção tenta iniciar o pagamento manual")
    public void iniciarPagamentoManual() {
        mundo.resposta = mundo.comoJson("recepcionista").body(Map.of("orcamentoUuid", mundo.orcamento))
                .post(API + "/pagamentos");
    }

    @Então("o pagamento manual está {string}")
    public void pagamentoManualEsta(String status) {
        var pagamento = mundo.como("recepcionista").get(API + "/pagamentos/" + mundo.pagamentoManual);
        assertThat(pagamento.jsonPath().getString("status")).isEqualTo(status);
    }

    @Então("o pagamento é estornado no Mercado Pago")
    public void estornadoNoMercadoPago() {
        assertThat(mercadoPago.estornados()).contains(pedido().getString("mercadoPagoOrderId"));
    }

    private io.restassured.path.json.JsonPath pedido() {
        var resposta = mundo.como("recepcionista").get(PEDIDOS + "/" + mundo.pedido);
        assertThat(resposta.statusCode()).isEqualTo(200);
        return resposta.jsonPath();
    }

    private void guardarPedidoDaOs() {
        var uuids = mundo.consultar("select uuid from pedidos_pagamento where ordem_servico_uuid = ? order by id desc",
                mundo.ordemServico);
        if (!uuids.isEmpty()) {
            mundo.pedido = uuids.get(0);
        }
    }

    private void enviarWebhook(String orderId, String assinatura) {
        var requisicao = mundo.http().contentType(io.restassured.http.ContentType.JSON)
                .header("x-request-id", "req-bdd")
                .body(Map.of("type", "order", "action", "order.updated", "data", Map.of("id", orderId)));
        if (assinatura != null) {
            requisicao.header("x-signature", assinatura);
        }
        mundo.resposta = requisicao.post(API + "/mercado-pago/webhooks");
    }

    private static String assinar(String orderId, long ts) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SEGREDO_WEBHOOK.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String manifesto = "id:" + orderId + ";request-id:req-bdd;ts:" + ts + ";";
            return "ts=" + ts + ",v1="
                    + HexFormat.of().formatHex(mac.doFinal(manifesto.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
