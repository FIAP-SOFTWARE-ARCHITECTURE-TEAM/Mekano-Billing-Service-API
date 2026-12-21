package com.fiap.mekano.billing.infrastructure.auth;

import jakarta.ws.rs.WebApplicationException;

import java.util.function.Function;

/** Fornece o token de serviço do Billing (RN-046, RN-063) para as chamadas ao Registry e à OS. */
@FunctionalInterface
public interface ServiceTokenProvider {

    /** JWT de serviço vigente (sem o prefixo {@code Bearer}). */
    String token();

    /** Descarta o token em cache (ex.: o serviço chamado respondeu 401); o próximo {@link #token()} renova. */
    default void invalidar() {
    }

    /**
     * Executa a chamada com {@code Bearer <token>}. Se o serviço responder 401 (token revogado ou expirado
     * antes do {@code exp}), invalida o token e tenta uma única vez com um token novo.
     */
    default <T> T comToken(Function<String, T> chamada) {
        try {
            return chamada.apply("Bearer " + token());
        } catch (WebApplicationException exception) {
            if (exception.getResponse().getStatus() != 401) {
                throw exception;
            }
            invalidar();
            return chamada.apply("Bearer " + token());
        }
    }
}
