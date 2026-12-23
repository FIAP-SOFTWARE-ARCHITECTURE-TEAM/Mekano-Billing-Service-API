package com.fiap.mekano.billing.infrastructure.os;

import com.fasterxml.jackson.databind.JsonNode;
import com.fiap.mekano.billing.domain.exception.ServicoIndisponivelException;
import com.fiap.mekano.billing.domain.port.out.OrdemServicoConsultaPort;
import com.fiap.mekano.billing.infrastructure.auth.ServiceTokenProvider;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;

import java.util.Optional;
import java.util.UUID;

public class OrdemServicoConsultaAdapter implements OrdemServicoConsultaPort {

    private final OrdemServicoRestClient client;
    private final ServiceTokenProvider tokens;

    public OrdemServicoConsultaAdapter(OrdemServicoRestClient client, ServiceTokenProvider tokens) {
        this.client = client;
        this.tokens = tokens;
    }

    @Override
    public Optional<OrdemServicoConsultada> consultar(UUID ordemServicoUuid) {
        try {
            JsonNode os = tokens.comToken(
                    autorizacao -> client.consultar(autorizacao, ordemServicoUuid.toString()));
            return Optional.of(new OrdemServicoConsultada(ordemServicoUuid, lerCliente(os)));
        } catch (WebApplicationException exception) {
            if (exception.getResponse().getStatus() == 404) {
                return Optional.empty();
            }
            throw new ServicoIndisponivelException("serviço de OS indisponível", exception);
        } catch (ProcessingException exception) {
            throw new ServicoIndisponivelException("serviço de OS indisponível", exception);
        }
    }

    private static UUID lerCliente(JsonNode os) {
        if (os == null || !os.hasNonNull("clienteUuid")) {
            return null;
        }
        try {
            return UUID.fromString(os.get("clienteUuid").asText());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
