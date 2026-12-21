package com.fiap.mekano.billing.infrastructure.registry;

import com.fasterxml.jackson.databind.JsonNode;
import com.fiap.mekano.billing.domain.port.out.ClienteContatoPort;
import com.fiap.mekano.billing.infrastructure.auth.ServiceTokenProvider;

import java.util.Optional;
import java.util.UUID;

/** Consulta o telefone no Registry com o token de serviço do Billing (RN-061); não guarda nem loga o número. */
public class RegistryClienteContatoAdapter implements ClienteContatoPort {

    private final RegistryClienteRestClient client;
    private final ServiceTokenProvider tokens;

    public RegistryClienteContatoAdapter(RegistryClienteRestClient client, ServiceTokenProvider tokens) {
        this.client = client;
        this.tokens = tokens;
    }

    @Override
    public Optional<String> buscarTelefone(UUID clienteUuid) {
        JsonNode cliente = tokens.comToken(autorizacao -> client.buscar(autorizacao, clienteUuid.toString()));
        if (cliente == null || !cliente.hasNonNull("telefone")) {
            return Optional.empty();
        }
        String telefone = cliente.get("telefone").asText();
        return telefone.isBlank() ? Optional.empty() : Optional.of(telefone);
    }
}
