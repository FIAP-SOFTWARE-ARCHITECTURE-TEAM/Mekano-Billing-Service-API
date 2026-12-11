package com.fiap.mekano.billing.rest.api.exception;

import com.fiap.mekano.billing.domain.exception.MercadoPagoException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

@Provider
@ApplicationScoped
public class MercadoPagoExceptionMapper implements ExceptionMapper<MercadoPagoException> {

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(MercadoPagoException exception) {
        ProblemDetails problem = new ProblemDetails(
                "about:blank",
                "Falha no Mercado Pago",
                502,
                exception.getMessage(),
                uriInfo.getRequestUri().getPath());
        return Response.status(502)
                .type("application/problem+json")
                .entity(problem)
                .build();
    }
}
