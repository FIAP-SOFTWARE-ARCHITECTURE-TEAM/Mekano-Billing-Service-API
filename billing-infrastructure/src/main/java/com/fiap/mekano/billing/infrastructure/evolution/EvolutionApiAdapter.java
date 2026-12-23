package com.fiap.mekano.billing.infrastructure.evolution;

import com.fiap.mekano.billing.domain.port.out.EvolutionApiPort;

/** Envio real pela Evolution API (instância {@code mekano}); a chave vem de segredo, nunca do repositório. */
public class EvolutionApiAdapter implements EvolutionApiPort {

    private final EvolutionRestClient client;
    private final String apiKey;
    private final String instance;

    public EvolutionApiAdapter(EvolutionRestClient client, String apiKey, String instance) {
        this.client = client;
        this.apiKey = apiKey;
        this.instance = instance;
    }

    @Override
    public void enviarTexto(String numeroComDdi, String texto) {
        client.enviarTexto(apiKey, instance, new EvolutionRestClient.TextoRequest(numeroComDdi, texto));
    }
}
