package com.fiap.mekano.billing.infrastructure.mercadopago.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MercadoPagoOrderRequest(
        String type,
        @JsonProperty("total_amount") @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal totalAmount,
        String description,
        @JsonProperty("external_reference") String externalReference,
        @JsonProperty("expiration_time") String expirationTime,
        Config config,
        Transactions transactions
) {

    public record Config(Qr qr) {
    }

    public record Qr(@JsonProperty("external_pos_id") String externalPosId, String mode) {
    }

    public record Transactions(List<Payment> payments) {
    }

    public record Payment(@JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount) {
    }
}
