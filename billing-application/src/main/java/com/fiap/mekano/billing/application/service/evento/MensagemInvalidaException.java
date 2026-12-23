package com.fiap.mekano.billing.application.service.evento;

/** Mensagem ilegível ou incompleta: vai direto à DLQ, sem novas entregas (RN-047, ERR-015). */
public class MensagemInvalidaException extends RuntimeException {

    public MensagemInvalidaException(String message) {
        super(message);
    }

    public MensagemInvalidaException(String message, Throwable cause) {
        super(message, cause);
    }
}
