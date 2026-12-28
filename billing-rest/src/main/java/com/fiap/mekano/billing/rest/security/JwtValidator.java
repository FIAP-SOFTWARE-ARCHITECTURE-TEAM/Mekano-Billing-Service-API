package com.fiap.mekano.billing.rest.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.exception.DomainException;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Valida o JWT dos serviços (RN-046, SECURITY.md §1.1): assinatura Ed25519 ({@code alg} exatamente
 * {@code EdDSA}), {@code iss} e {@code aud} = {@code mekano-api}, {@code exp}/{@code nbf} e {@code sub}.
 * Falha fechada: sem chave pública configurada, nenhum token é aceito. Token e claims nunca vão para o log.
 */
@ApplicationScoped
public class JwtValidator {

    private static final byte[] PREFIXO_SPKI_ED25519 = {
            0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00};
    private static final String MENSAGEM = "token ausente, inválido ou expirado";

    private final JwtConfig config;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    private volatile PublicKey chavePublica;

    @Inject
    public JwtValidator(JwtConfig config, ObjectMapper objectMapper, Clock clock) {
        this.config = config;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** @throws DomainException 401 quando o token não é aceito */
    public Identidade validar(String token) {
        if (token == null || token.isBlank()) {
            throw nao("token ausente");
        }
        String[] partes = token.split("\\.", -1);
        if (partes.length != 3) {
            throw nao("estrutura inválida");
        }
        JsonNode cabecalho = lerJson(partes[0]);
        if (!"EdDSA".equals(cabecalho.path("alg").asText(""))) {
            throw nao("algoritmo não aceito");
        }
        verificarAssinatura(partes[0] + "." + partes[1], partes[2]);
        JsonNode claims = lerJson(partes[1]);
        verificarClaims(claims);
        List<String> groups = new ArrayList<>();
        claims.path("groups").forEach(grupo -> {
            if (grupo.isTextual()) {
                groups.add(grupo.asText());
            }
        });
        return new Identidade(claims.get("sub").asText(), claims.path("name").asText(null), groups);
    }

    private void verificarClaims(JsonNode claims) {
        Instant agora = clock.instant();
        Duration tolerancia = config.clockSkew();
        if (!config.issuer().equals(claims.path("iss").asText(""))) {
            throw nao("iss inválido");
        }
        if (!contemAudiencia(claims.path("aud"))) {
            throw nao("aud inválido");
        }
        if (!claims.path("exp").canConvertToLong()
                || !agora.minus(tolerancia).isBefore(Instant.ofEpochSecond(claims.get("exp").asLong()))) {
            throw nao("token expirado ou sem exp");
        }
        if (claims.hasNonNull("nbf") && claims.get("nbf").canConvertToLong()
                && agora.plus(tolerancia).isBefore(Instant.ofEpochSecond(claims.get("nbf").asLong()))) {
            throw nao("token ainda não vigente");
        }
        if (claims.path("sub").asText("").isBlank()) {
            throw nao("sub ausente");
        }
    }

    private boolean contemAudiencia(JsonNode aud) {
        if (aud.isTextual()) {
            return config.audience().equals(aud.asText());
        }
        for (JsonNode valor : aud) {
            if (valor.isTextual() && config.audience().equals(valor.asText())) {
                return true;
            }
        }
        return false;
    }

    private void verificarAssinatura(String assinado, String assinaturaBase64) {
        try {
            Signature verificador = Signature.getInstance("Ed25519");
            verificador.initVerify(chave());
            verificador.update(assinado.getBytes(StandardCharsets.US_ASCII));
            if (!verificador.verify(Base64.getUrlDecoder().decode(assinaturaBase64))) {
                throw nao("assinatura inválida");
            }
        } catch (IllegalArgumentException | GeneralSecurityException exception) {
            throw nao("assinatura ilegível");
        }
    }

    private JsonNode lerJson(String parteBase64) {
        try {
            JsonNode no = objectMapper.readTree(Base64.getUrlDecoder().decode(parteBase64));
            if (no == null || !no.isObject()) {
                throw nao("parte do token não é objeto");
            }
            return no;
        } catch (java.io.IOException | IllegalArgumentException exception) {
            throw nao("parte do token ilegível");
        }
    }

    private PublicKey chave() {
        PublicKey atual = chavePublica;
        if (atual == null) {
            atual = carregarChave();
            chavePublica = atual;
        }
        return atual;
    }

    private PublicKey carregarChave() {
        String configurada = config.publicKey().filter(valor -> !valor.isBlank()).orElse(null);
        if (configurada == null) {
            Log.error("Validação de JWT sem chave pública: configure mekano.security.jwt.public-key (JWT_PUBLIC_KEY)");
            throw new DomainException(401, MENSAGEM);
        }
        try {
            byte[] der = Base64.getMimeDecoder().decode(configurada
                    .replaceAll("-----(BEGIN|END) [A-Z ]+-----", "").replaceAll("\\s", ""));
            if (der.length == 32) {
                byte[] spki = new byte[PREFIXO_SPKI_ED25519.length + der.length];
                System.arraycopy(PREFIXO_SPKI_ED25519, 0, spki, 0, PREFIXO_SPKI_ED25519.length);
                System.arraycopy(der, 0, spki, PREFIXO_SPKI_ED25519.length, der.length);
                der = spki;
            }
            return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der));
        } catch (IllegalArgumentException | GeneralSecurityException exception) {
            Log.error("Chave pública do JWT inválida (esperada Ed25519)");
            throw new DomainException(401, MENSAGEM);
        }
    }

    private DomainException nao(String motivo) {
        Log.debugf("JWT recusado: %s", motivo);
        return new DomainException(401, MENSAGEM);
    }
}
