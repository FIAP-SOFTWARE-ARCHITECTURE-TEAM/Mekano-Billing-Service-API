package com.fiap.mekano.billing.domain.exception;

/**
 * Serviço de outro bounded context (ex.: OS) indisponível: não é regra de negócio (4xx), mapeado para 503.
 */
public class ServicoIndisponivelException extends RuntimeException {

    public ServicoIndisponivelException(String message) {
        super(message);
    }

    public ServicoIndisponivelException(String message, Throwable cause) {
        super(message, cause);
    }
}
