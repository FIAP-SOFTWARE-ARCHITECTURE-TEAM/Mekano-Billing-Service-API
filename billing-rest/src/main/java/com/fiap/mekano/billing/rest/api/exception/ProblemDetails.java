package com.fiap.mekano.billing.rest.api.exception;

public record ProblemDetails(
        String type,
        String title,
        int status,
        String detail,
        String instance
) {
}
