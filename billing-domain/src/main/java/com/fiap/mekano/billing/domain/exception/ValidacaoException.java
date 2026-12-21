package com.fiap.mekano.billing.domain.exception;

/** Dado de entrada inválido (HTTP 400). Regras de estado usam {@link EstadoInvalidoException} (409). */
public class ValidacaoException extends DomainException {

    public ValidacaoException(String message) {
        super(400, message);
    }
}
