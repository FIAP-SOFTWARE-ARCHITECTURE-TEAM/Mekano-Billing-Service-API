package com.fiap.mekano.billing.domain.exception;

/**
 * Falha de comunicação ou de negócio com a API do Mercado Pago.
 */
public class MercadoPagoException extends RuntimeException {

    public MercadoPagoException(String message) {
        super(message);
    }

    public MercadoPagoException(String message, Throwable cause) {
        super(message, cause);
    }
}
