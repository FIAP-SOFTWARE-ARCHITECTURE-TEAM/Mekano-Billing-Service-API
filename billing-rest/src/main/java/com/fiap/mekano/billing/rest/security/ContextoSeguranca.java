package com.fiap.mekano.billing.rest.security;

import com.fiap.mekano.billing.domain.exception.DomainException;
import jakarta.enterprise.context.RequestScoped;

/** Identidade da requisição corrente, preenchida pelo {@link JwtAuthenticationFilter}. */
@RequestScoped
public class ContextoSeguranca {

    private Identidade identidade;

    public void definir(Identidade identidade) {
        this.identidade = identidade;
    }

    public Identidade identidade() {
        if (identidade == null) {
            throw new DomainException(401, "token ausente, inválido ou expirado");
        }
        return identidade;
    }
}
