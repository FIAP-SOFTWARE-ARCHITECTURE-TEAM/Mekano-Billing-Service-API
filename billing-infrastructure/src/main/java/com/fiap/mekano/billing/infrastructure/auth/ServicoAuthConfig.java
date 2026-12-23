package com.fiap.mekano.billing.infrastructure.auth;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

import java.time.Duration;
import java.util.Optional;

/** Credencial do Billing no login de serviço (RN-063); o segredo vem do ambiente, nunca do repositório. */
@ConfigMapping(prefix = "mekano.auth.servico")
public interface ServicoAuthConfig {

    Optional<String> identificador();

    Optional<String> segredo();

    /** Renova o token com esta antecedência do {@code exp}, para não enviar um token prestes a expirar. */
    @WithName("margem-renovacao")
    @WithDefault("30s")
    Duration margemRenovacao();
}
