package com.fiap.mekano.billing.infrastructure.os;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

/**
 * OS-Service: {@code GET /api/v1/os/{id}} (API_CONTRACTS §1.2), com token de serviço. Devolve o
 * {@code clienteUuid} da OS, que o {@code GET /os/{id}/status} (só {@code {id, status}}) não traz.
 */
@RegisterRestClient(configKey = "ordem-servico")
@Path("/os")
@Produces(MediaType.APPLICATION_JSON)
public interface OrdemServicoRestClient {

    @GET
    @Path("/{id}")
    JsonNode consultar(@HeaderParam("Authorization") String authorization, @PathParam("id") String id);
}
