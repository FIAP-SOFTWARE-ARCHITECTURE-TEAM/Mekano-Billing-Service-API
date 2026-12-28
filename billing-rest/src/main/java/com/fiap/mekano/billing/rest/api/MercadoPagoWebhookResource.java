package com.fiap.mekano.billing.rest.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.application.service.pedidopagamento.MercadoPagoWebhookService;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.rest.security.Publico;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.Map;

@Publico
@RequestScoped
@Path("/mercado-pago/webhooks")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Webhooks Mercado Pago",
        description = "Recebimento de notificações assíncronas do Mercado Pago.")
public class MercadoPagoWebhookResource {

    private final MercadoPagoWebhookService webhookService;
    private final ObjectMapper objectMapper;

    @Inject
    public MercadoPagoWebhookResource(MercadoPagoWebhookService webhookService,
                                      ObjectMapper objectMapper) {
        this.webhookService = webhookService;
        this.objectMapper = objectMapper;
    }

    @POST
    @Operation(operationId = "receberWebhookMercadoPago",
            summary = "Recebe notificações do Mercado Pago",
            description = "Processa notificações de order (por exemplo, order.processed), extrai o "
                    + "identificador em data.id (ou id) e sincroniza o pedido correspondente. A assinatura "
                    + "x-signature é sempre obrigatória e conferida com MERCADO_PAGO_WEBHOOK_SECRET (HMAC-SHA256 "
                    + "sobre id, x-request-id e ts), com ts dentro da janela de tolerância; sem segredo "
                    + "configurado, sem assinatura ou sem identificador do pedido a resposta é 401 (RN-027).")
    @APIResponses({
            @APIResponse(responseCode = "200", description = "Notificação processada"),
            @APIResponse(responseCode = "400", description = "Corpo ausente ou inválido"),
            @APIResponse(responseCode = "401", description = "Assinatura inválida ou ausente (conferida antes de ler o corpo)")
    })
    public Response receber(
            @RequestBody(description = "Payload JSON enviado pelo Mercado Pago. O Billing lê o ID do "
                    + "pedido em data.id ou, na ausência, em id.", required = true)
            String body,
            @Parameter(description = "Assinatura HMAC-SHA256 no formato ts=...,v1=...")
            @HeaderParam("x-signature") String signature,
            @Parameter(description = "Identificador da requisição usado no manifesto da assinatura")
            @HeaderParam("x-request-id") String requestId) {
        webhookService.exigirCabecalhoDeAssinatura(signature);
        String orderId = extrairOrderId(body);
        webhookService.processar(orderId, signature, requestId);
        return Response.ok(Map.of("status", "ok")).build();
    }

    private String extrairOrderId(String body) {
        if (body == null || body.isBlank()) {
            throw new DomainException(400, "corpo do webhook é obrigatório");
        }
        try {
            JsonNode json = objectMapper.readTree(body);
            JsonNode dataId = json.path("data").path("id");
            if (dataId.isTextual() || dataId.isNumber()) {
                return dataId.asText();
            }
            JsonNode id = json.path("id");
            if (id.isTextual() || id.isNumber()) {
                return id.asText();
            }
            return null;
        } catch (JsonProcessingException exception) {
            throw new DomainException(400, "corpo do webhook inválido");
        }
    }
}
