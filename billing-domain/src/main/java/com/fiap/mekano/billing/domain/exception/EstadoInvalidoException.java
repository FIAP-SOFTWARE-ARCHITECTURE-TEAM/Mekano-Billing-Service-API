package com.fiap.mekano.billing.domain.exception;

/** Operação incompatível com o estado atual do recurso (HTTP 409). */
public class EstadoInvalidoException extends DomainException {

    public EstadoInvalidoException(String message) {
        super(409, message);
    }
}
