package com.fiap.mekano.billing.infrastructure.mercadopago;

import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import com.fiap.mekano.billing.infrastructure.mercadopago.client.MercadoPagoOrdersRestClient;
import com.fiap.mekano.billing.infrastructure.mercadopago.client.MercadoPagoPosRestClient;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import org.eclipse.microprofile.rest.client.inject.RestClient;

@ApplicationScoped
public class MercadoPagoGatewayProducer {

    @Inject
    MercadoPagoConfig config;

    @Inject
    @RestClient
    MercadoPagoOrdersRestClient ordersClient;

    @Inject
    @RestClient
    MercadoPagoPosRestClient posClient;

    @Produces
    @ApplicationScoped
    public MercadoPagoGatewayPort mercadoPagoGateway() {
        if (config.gateway() == null || config.gateway().isBlank()
                || "fake".equalsIgnoreCase(config.gateway())) {
            return new FakeMercadoPagoGateway();
        }
        return new MercadoPagoGatewayAdapter(ordersClient, posClient, config);
    }
}
