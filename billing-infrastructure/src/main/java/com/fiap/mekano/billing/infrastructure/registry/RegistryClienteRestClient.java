package com.fiap.mekano.billing.infrastructure.registry;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

/** Registry-Service: {@code GET /api/v4/clientes/{uuid}} (devolve também cliente inativo, RN-033). */
@RegisterRestClient(configKey = "registry")
@Path("/clientes")
@Produces(MediaType.APPLICATION_JSON)
public interface RegistryClienteRestClient {

    @GET
    @Path("/{uuid}")
    JsonNode buscar(@HeaderParam("Authorization") String authorization, @PathParam("uuid") String uuid);
}
