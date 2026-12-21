package com.fiap.mekano.billing.rest.security;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

import java.time.Duration;
import java.util.Optional;

/** Validação do JWT EdDSA emitido pelo login do Mekano (SECURITY.md §1.1): só a chave pública fica aqui. */
@ConfigMapping(prefix = "mekano.security.jwt")
public interface JwtConfig {

    /** Chave pública Ed25519: PEM, ou Base64 do DER (SubjectPublicKeyInfo), ou Base64 dos 32 bytes crus. */
    @WithName("public-key")
    Optional<String> publicKey();

    @WithDefault("mekano-api")
    String issuer();

    @WithDefault("mekano-api")
    String audience();

    /** Tolerância de relógio entre o emissor e o Billing para {@code exp} e {@code nbf}. */
    @WithName("clock-skew")
    @WithDefault("30s")
    Duration clockSkew();
}
