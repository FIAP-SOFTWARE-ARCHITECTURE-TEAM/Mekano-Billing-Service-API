package com.fiap.mekano.billing.rest.api.dto;

public record MercadoPagoConfiguracaoResponse(
        String gateway,
        boolean accessTokenConfigurado,
        String userId,
        String externalPosId,
        String notificationUrl,
        boolean webhookSecretConfigurado,
        boolean simulacaoPermitida
) {
}
