package com.fiap.mekano.billing.application.service.pedidopagamento;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

import java.time.Duration;
import java.util.Optional;

/** Validação do webhook do Mercado Pago (RN-027): segredo do HMAC e janela de tolerância do {@code ts}. */
@ConfigMapping(prefix = "mekano.mercado-pago")
public interface MercadoPagoWebhookConfig {

    @WithName("webhook-secret")
    Optional<String> webhookSecret();

    /** Diferença máxima entre o {@code ts} da assinatura e o relógio do serviço (proteção contra replay). */
    @WithName("webhook-tolerancia")
    @WithDefault("5m")
    Duration webhookTolerancia();
}
