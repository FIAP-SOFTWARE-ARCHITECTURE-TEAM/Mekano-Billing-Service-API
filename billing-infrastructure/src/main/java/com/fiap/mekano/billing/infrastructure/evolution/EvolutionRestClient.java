package com.fiap.mekano.billing.infrastructure.evolution;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

/** Evolution API v2: {@code POST /message/sendText/{instance}} com o cabeçalho {@code apikey}. */
@RegisterRestClient(configKey = "evolution")
@Path("/message")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public interface EvolutionRestClient {

    record TextoRequest(String number, String text) {
    }

    @POST
    @Path("/sendText/{instance}")
    void enviarTexto(@HeaderParam("apikey") String apiKey, @PathParam("instance") String instance,
                     TextoRequest request);
}
