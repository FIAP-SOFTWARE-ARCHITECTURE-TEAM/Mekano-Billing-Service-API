package com.fiap.mekano.billing.rest.api.exception;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.util.stream.Collectors;

@Provider
@ApplicationScoped
public class ValidationExceptionMapper implements ExceptionMapper<ConstraintViolationException> {

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(ConstraintViolationException exception) {
        String detail = exception.getConstraintViolations().stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        ProblemDetails problem = new ProblemDetails(
                "about:blank",
                "Requisicao invalida",
                400,
                detail.isBlank() ? "payload invalido" : detail,
                uriInfo.getRequestUri().getPath());
        return Response.status(400)
                .type("application/problem+json")
                .entity(problem)
                .build();
    }
}
