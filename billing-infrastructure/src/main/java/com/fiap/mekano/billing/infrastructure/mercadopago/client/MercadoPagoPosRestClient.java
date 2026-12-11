package com.fiap.mekano.billing.infrastructure.mercadopago.client;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

@RegisterRestClient(configKey = "mercado-pago-pos")
@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public interface MercadoPagoPosRestClient {

    @GET
    @Path("/v2/pos")
    JsonNode listarPos(
            @HeaderParam("Authorization") String authorization,
            @QueryParam("external_id") String externalId,
            @QueryParam("external_store_id") String externalStoreId);

    @GET
    @Path("/users/{userId}/stores/search")
    JsonNode listarLojas(
            @HeaderParam("Authorization") String authorization,
            @PathParam("userId") String userId,
            @QueryParam("external_id") String externalId);
}
