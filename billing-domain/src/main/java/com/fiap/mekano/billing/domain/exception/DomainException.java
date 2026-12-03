package com.fiap.mekano.billing.domain.exception;

public class DomainException extends RuntimeException {

    private final int status;

    public DomainException(String message) {
        this(422, message);
    }

    public DomainException(int status, String message) {
        super(message);
        if (status < 400 || status > 499) {
            throw new IllegalArgumentException("status de erro deve ser HTTP 4xx");
        }
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
