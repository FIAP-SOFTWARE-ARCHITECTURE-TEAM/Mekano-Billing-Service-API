package com.fiap.mekano.billing.infrastructure.mercadopago.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MercadoPagoOrderRequestTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void serializaValoresComoStringEEnviaQrDinamico() throws Exception {
        MercadoPagoOrderRequest request = new MercadoPagoOrderRequest(
                "qr",
                new BigDecimal("150.00"),
                "Serviço",
                "MEKANO_123",
                "PT24H",
                new MercadoPagoOrderRequest.Config(
                        new MercadoPagoOrderRequest.Qr("POS-EXTERNO", "dynamic")),
                new MercadoPagoOrderRequest.Transactions(
                        List.of(new MercadoPagoOrderRequest.Payment(new BigDecimal("150.00")))));

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(request));

        assertThat(json.get("type").asText()).isEqualTo("qr");
        assertThat(json.get("total_amount").isTextual()).isTrue();
        assertThat(json.get("total_amount").asText()).isEqualTo("150.00");
        assertThat(json.at("/config/qr/external_pos_id").asText()).isEqualTo("POS-EXTERNO");
        assertThat(json.at("/config/qr/mode").asText()).isEqualTo("dynamic");
        assertThat(json.at("/transactions/payments/0/amount").isTextual()).isTrue();
        assertThat(json.at("/transactions/payments/0/amount").asText()).isEqualTo("150.00");
        assertThat(json.has("notification_url")).isFalse();
    }
}
