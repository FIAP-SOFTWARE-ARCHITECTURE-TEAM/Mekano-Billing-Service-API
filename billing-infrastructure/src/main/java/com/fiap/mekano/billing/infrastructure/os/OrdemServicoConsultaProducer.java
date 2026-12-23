package com.fiap.mekano.billing.infrastructure.os;

import com.fiap.mekano.billing.domain.port.out.OrdemServicoConsultaPort;
import com.fiap.mekano.billing.infrastructure.auth.ServicoTokenCliente;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;

@ApplicationScoped
public class OrdemServicoConsultaProducer {

    @ConfigProperty(name = "mekano.os.gateway", defaultValue = "fake")
    String gateway;

    @Inject
    @RestClient
    OrdemServicoRestClient client;

    @Inject
    ServicoTokenCliente tokens;

    @Produces
    @ApplicationScoped
    public OrdemServicoConsultaPort ordemServicoConsulta() {
        if (!"rest".equalsIgnoreCase(gateway)) {
            return new FakeOrdemServicoConsulta();
        }
        tokens.exigirConfigurado("os.gateway=rest");
        return new OrdemServicoConsultaAdapter(client, tokens);
    }
}
