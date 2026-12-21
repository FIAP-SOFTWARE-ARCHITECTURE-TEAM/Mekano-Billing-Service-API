package com.fiap.mekano.billing.rest.api.exception;

import com.fiap.mekano.billing.domain.exception.DomainException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

@Provider
@ApplicationScoped
public class DomainExceptionMapper implements ExceptionMapper<DomainException> {

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(DomainException exception) {
        int status = exception.getStatus();
        ProblemDetails problem = new ProblemDetails(
                "about:blank",
                title(status),
                status,
                exception.getMessage(),
                uriInfo.getRequestUri().getPath());
        return Response.status(status)
                .type("application/problem+json")
                .entity(problem)
                .build();
    }

    private String title(int status) {
        return switch (status) {
            case 400 -> "Requisicao invalida";
            case 401 -> "Nao autenticado";
            case 403 -> "Acesso negado";
            case 404 -> "Recurso nao encontrado";
            case 409 -> "Conflito de estado";
            case 503 -> "Servico indisponivel";
            default -> "Requisicao rejeitada";
        };
    }
}
