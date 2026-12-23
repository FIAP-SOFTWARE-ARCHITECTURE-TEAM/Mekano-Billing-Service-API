package com.fiap.mekano.billing.infrastructure.registry;

import com.fiap.mekano.billing.domain.port.out.ClienteContatoPort;
import com.fiap.mekano.billing.infrastructure.auth.ServicoTokenCliente;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;

@ApplicationScoped
public class ClienteContatoProducer {

    @ConfigProperty(name = "mekano.registry.gateway", defaultValue = "fake")
    String gateway;

    @Inject
    @RestClient
    RegistryClienteRestClient client;

    @Inject
    ServicoTokenCliente tokens;

    @Produces
    @ApplicationScoped
    public ClienteContatoPort clienteContato() {
        if (!"rest".equalsIgnoreCase(gateway)) {
            return new FakeClienteContato();
        }
        tokens.exigirConfigurado("registry.gateway=rest");
        return new RegistryClienteContatoAdapter(client, tokens);
    }
}
