package com.fiap.mekano.billing.rest.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.rest.api.support.TokensTeste;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtValidatorTest {

    static final String PUBLICA = "MCowBQYDK2VwAyEA/N7v/mK+HB1aXr/HgUYPTJcviqXvyKVffiPvlxI/Hmk=";

    Optional<String> chave = Optional.of(PUBLICA);
    JwtValidator validator;

    @BeforeEach
    void setUp() {
        validator = novo(() -> chave);
    }

    private JwtValidator novo(java.util.function.Supplier<Optional<String>> chaveConfigurada) {
        return new JwtValidator(new JwtConfig() {
            @Override
            public Optional<String> publicKey() {
                return chaveConfigurada.get();
            }

            @Override
            public String issuer() {
                return "mekano-api";
            }

            @Override
            public String audience() {
                return "mekano-api";
            }

            @Override
            public Duration clockSkew() {
                return Duration.ofSeconds(30);
            }
        }, new ObjectMapper(), Clock.fixed(Instant.now(), ZoneOffset.UTC));
    }

    @Test
    void aceitaTokenValidoEExtraiSubENomeEPerfis() {
        Identidade identidade = validator.validar(TokensTeste.token("cliente-1", "cliente"));

        assertEquals("cliente-1", identidade.sub());
        assertEquals("Teste", identidade.nome());
        assertTrue(identidade.somenteCliente());
        assertTrue(identidade.permite(new String[]{Perfis.CLIENTE}));
        assertFalse(identidade.permite(new String[]{Perfis.RECEPCIONISTA}));
    }

    @Test
    void aceitaChaveEmPemEEmBase64Cru() {
        String pem = "-----BEGIN PUBLIC KEY-----\n" + PUBLICA + "\n-----END PUBLIC KEY-----";
        chave = Optional.of(pem);
        assertEquals("u", novo(() -> chave).validar(TokensTeste.token("u", "cliente")).sub());

        byte[] spki = Base64.getDecoder().decode(PUBLICA);
        byte[] cru = java.util.Arrays.copyOfRange(spki, spki.length - 32, spki.length);
        chave = Optional.of(Base64.getEncoder().encodeToString(cru));
        assertEquals("u", novo(() -> chave).validar(TokensTeste.token("u", "cliente")).sub());
    }

    @Test
    void recusaTokenAusenteMalformadoOuComAssinaturaAdulterada() {
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar(null)).getStatus());
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar(" ")).getStatus());
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar("a.b")).getStatus());
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar("!!.!!.!!")).getStatus());

        String valido = TokensTeste.token("u", "cliente");
        String[] partes = valido.split("\\.");
        String payloadAdulterado = Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"iss\":\"mekano-api\",\"aud\":\"mekano-api\",\"sub\":\"outro\",\"groups\":[\"administrador\"],\"exp\":9999999999}"
                        .getBytes());
        assertEquals(401, assertThrows(DomainException.class,
                () -> validator.validar(partes[0] + "." + payloadAdulterado + "." + partes[2])).getStatus());
    }

    @Test
    void recusaAlgoritmoDiferenteDeEdDsaIssAudExpiradoEAindaNaoVigente() {
        Instant agora = Instant.now();
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar(TokensTeste.token(
                "none", "mekano-api", "mekano-api", "u", agora.minusSeconds(5), agora.plusSeconds(60), "cliente")))
                .getStatus());
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar(TokensTeste.token(
                "EdDSA", "outro", "mekano-api", "u", agora.minusSeconds(5), agora.plusSeconds(60), "cliente")))
                .getStatus());
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar(TokensTeste.token(
                "EdDSA", "mekano-api", "outra", "u", agora.minusSeconds(5), agora.plusSeconds(60), "cliente")))
                .getStatus());
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar(TokensTeste.token(
                "EdDSA", "mekano-api", "mekano-api", "u", agora.minusSeconds(900), agora.minusSeconds(120),
                "cliente"))).getStatus());
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar(TokensTeste.token(
                "EdDSA", "mekano-api", "mekano-api", "u", agora.plusSeconds(300), agora.plusSeconds(900),
                "cliente"))).getStatus());
        assertEquals(401, assertThrows(DomainException.class, () -> validator.validar(TokensTeste.token(
                "EdDSA", "mekano-api", "mekano-api", " ", agora.minusSeconds(5), agora.plusSeconds(60), "cliente")))
                .getStatus());
    }

    @Test
    void semChavePublicaOuComChaveInvalidaFalhaFechado() {
        chave = Optional.empty();
        assertEquals(401, assertThrows(DomainException.class,
                () -> novo(() -> chave).validar(TokensTeste.token("u", "cliente"))).getStatus());
        chave = Optional.of("isto-nao-e-uma-chave");
        assertEquals(401, assertThrows(DomainException.class,
                () -> novo(() -> chave).validar(TokensTeste.token("u", "cliente"))).getStatus());
    }

    @Test
    void administradorHerdaRecepcaoMecanicoEAlmoxarifeMasNaoClienteNemServico() {
        Identidade admin = validator.validar(TokensTeste.token("a", "administrador"));
        assertTrue(admin.permite(new String[]{Perfis.RECEPCIONISTA}));
        assertTrue(admin.permite(new String[]{Perfis.MECANICO}));
        assertTrue(admin.permite(new String[]{Perfis.ALMOXARIFE}));
        assertFalse(admin.permite(new String[]{Perfis.CLIENTE}));
        assertFalse(admin.permite(new String[]{Perfis.SERVICO}));
        assertFalse(admin.somenteCliente());
    }

    @Test
    void tokenDeServicoCasaQualquerServiceDoisPontosEMecanicoNaoCasaRecepcao() {
        Identidade servico = validator.validar(TokensTeste.token("billing", "service:execution"));
        assertTrue(servico.permite(new String[]{Perfis.RECEPCIONISTA, Perfis.SERVICO}));
        assertFalse(servico.permite(new String[]{Perfis.RECEPCIONISTA}));

        Identidade mecanico = validator.validar(TokensTeste.token("m", "mecanico"));
        assertFalse(mecanico.permite(new String[]{Perfis.RECEPCIONISTA, Perfis.SERVICO}));
        assertTrue(mecanico.permite(new String[]{Perfis.MECANICO}));
    }
}
