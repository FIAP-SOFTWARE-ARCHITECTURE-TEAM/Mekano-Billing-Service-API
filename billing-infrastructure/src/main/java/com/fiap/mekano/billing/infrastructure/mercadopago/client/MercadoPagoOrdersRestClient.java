package com.fiap.mekano.billing.infrastructure.mercadopago.client;

import com.fiap.mekano.billing.infrastructure.mercadopago.dto.MercadoPagoOrderRequest;
import com.fiap.mekano.billing.infrastructure.mercadopago.dto.MercadoPagoOrderResponse;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

@RegisterRestClient(configKey = "mercado-pago")
@Path("/v1/orders")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public interface MercadoPagoOrdersRestClient {

    @POST
    MercadoPagoOrderResponse criar(
            @HeaderParam("Authorization") String authorization,
            @HeaderParam("X-Idempotency-Key") String idempotencyKey,
            MercadoPagoOrderRequest request);

    @GET
    @Path("/{id}")
    MercadoPagoOrderResponse consultar(
            @HeaderParam("Authorization") String authorization,
            @PathParam("id") String id);

    @POST
    @Path("/{id}/cancel")
    MercadoPagoOrderResponse cancelar(
            @HeaderParam("Authorization") String authorization,
            @PathParam("id") String id);

    /** Estorno total: corpo vazio (Orders API, refund-order). */
    @POST
    @Path("/{id}/refund")
    MercadoPagoOrderResponse estornar(
            @HeaderParam("Authorization") String authorization,
            @HeaderParam("X-Idempotency-Key") String idempotencyKey,
            @PathParam("id") String id);
}
