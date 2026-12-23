package com.fiap.mekano.billing.infrastructure.evolution;

import com.fiap.mekano.billing.domain.port.out.EvolutionApiPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import java.util.Optional;

@ApplicationScoped
public class EvolutionApiProducer {

    @ConfigProperty(name = "mekano.evolution.gateway", defaultValue = "fake")
    String gateway;

    @ConfigProperty(name = "mekano.evolution.api-key")
    Optional<String> apiKey;

    @ConfigProperty(name = "mekano.evolution.instance", defaultValue = "mekano")
    String instance;

    @Inject
    @RestClient
    EvolutionRestClient client;

    @Produces
    @ApplicationScoped
    public EvolutionApiPort evolutionApi() {
        if (!"evolution".equalsIgnoreCase(gateway)) {
            return new FakeEvolutionApi();
        }
        String chave = apiKey.filter(valor -> !valor.isBlank()).orElseThrow(() -> new IllegalStateException(
                "mekano.evolution.api-key (EVOLUTION_API_KEY) é obrigatório com gateway=evolution"));
        return new EvolutionApiAdapter(client, chave, instance);
    }
}
