package com.fiap.mekano.billing.infrastructure.mercadopago.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
public record MercadoPagoOrderResponse(
        String id,
        String status,
        @JsonProperty("status_detail") String statusDetail,
        @JsonProperty("external_reference") String externalReference,
        @JsonProperty("total_amount") BigDecimal totalAmount,
        @JsonProperty("type_response") TypeResponse typeResponse
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TypeResponse(@JsonProperty("qr_data") String qrData) {
    }
}
