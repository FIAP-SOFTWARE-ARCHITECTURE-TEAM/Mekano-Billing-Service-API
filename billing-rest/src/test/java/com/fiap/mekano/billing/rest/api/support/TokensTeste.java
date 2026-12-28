package com.fiap.mekano.billing.rest.api.support;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Emissor de JWT EdDSA só para testes: o par de chaves Ed25519 é fictício (a chave pública correspondente está
 * em {@code %test.mekano.security.jwt.public-key} do application.properties). Não é segredo de produção.
 */
public final class TokensTeste {

    public static final String CHAVE_PRIVADA_TESTE =
            "MC4CAQAwBQYDK2VwBCIEIMPVEFV7uqm4DoK7YbwDUHrzKQ5JoEDlswFYzB8cSmFB";

    private TokensTeste() {
    }

    public static String token(String sub, String... groups) {
        Instant agora = Instant.now();
        return token("EdDSA", "mekano-api", "mekano-api", sub, agora.minusSeconds(5), agora.plusSeconds(900), groups);
    }

    public static String token(String alg, String iss, String aud, String sub, Instant nbf, Instant exp,
                               String... groups) {
        String cabecalho = "{\"alg\":\"" + alg + "\",\"typ\":\"JWT\",\"kid\":\"mekano-ed25519-01\"}";
        String grupos = List.of(groups).stream().map(g -> "\"" + g + "\"").collect(Collectors.joining(","));
        String payload = "{\"iss\":\"" + iss + "\",\"aud\":\"" + aud + "\",\"sub\":\"" + sub + "\",\"name\":\"Teste\","
                + "\"groups\":[" + grupos + "],\"jti\":\"" + UUID.randomUUID() + "\",\"iat\":" + nbf.getEpochSecond()
                + ",\"nbf\":" + nbf.getEpochSecond() + ",\"exp\":" + exp.getEpochSecond() + "}";
        String assinado = base64(cabecalho) + "." + base64(payload);
        return assinado + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(assinar(assinado));
    }

    /** Define o JWT padrão do RestAssured: administrador (herda recepção e mecânico) e cliente. */
    public static void autenticarComoEquipeECliente() {
        RestAssured.requestSpecification = new RequestSpecBuilder()
                .addHeader("Authorization", "Bearer " + token(UUID.randomUUID().toString(), "administrador", "cliente"))
                .build();
    }

    private static String base64(String texto) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] assinar(String conteudo) {
        try {
            PrivateKey chave = KeyFactory.getInstance("Ed25519").generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(CHAVE_PRIVADA_TESTE)));
            Signature assinatura = Signature.getInstance("Ed25519");
            assinatura.initSign(chave);
            assinatura.update(conteudo.getBytes(StandardCharsets.US_ASCII));
            return assinatura.sign();
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
