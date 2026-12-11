package com.fiap.mekano.billing.infrastructure.mercadopago;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.util.Optional;

@ConfigMapping(prefix = "mekano.mercado-pago")
public interface MercadoPagoConfig {

    Optional<String> accessToken();

    Optional<String> userId();

    Optional<String> externalPosId();

    Optional<String> notificationUrl();

    Optional<String> webhookSecret();

    @WithDefault("fake")
    String gateway();

    @WithDefault("false")
    boolean permitirSimulacao();
}
