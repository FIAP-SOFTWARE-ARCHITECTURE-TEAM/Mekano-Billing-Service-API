package com.fiap.mekano.billing.domain.exception;

/**
 * Erro de domínio com status HTTP 4xx explícito. Não existe status padrão: entrada inválida usa
 * {@link ValidacaoException} (400) e conflito de estado usa {@link EstadoInvalidoException} (409).
 * O Billing não devolve 422 (ADR-004; ERROR_CATALOG §2 reserva o 422 ao ERR-020 da OS).
 */
public class DomainException extends RuntimeException {

    private final int status;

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
