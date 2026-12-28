package com.fiap.mekano.billing.rest.api.exception;

import com.fiap.mekano.billing.domain.exception.ServicoIndisponivelException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

@Provider
@ApplicationScoped
public class ServicoIndisponivelExceptionMapper implements ExceptionMapper<ServicoIndisponivelException> {

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(ServicoIndisponivelException exception) {
        ProblemDetails problem = new ProblemDetails(
                "about:blank",
                "Servico indisponivel",
                503,
                exception.getMessage(),
                uriInfo.getRequestUri().getPath());
        return Response.status(503)
                .type("application/problem+json")
                .entity(problem)
                .build();
    }
}
