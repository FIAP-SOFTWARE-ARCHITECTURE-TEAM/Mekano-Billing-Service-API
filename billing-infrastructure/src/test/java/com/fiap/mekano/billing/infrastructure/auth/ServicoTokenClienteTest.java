package com.fiap.mekano.billing.infrastructure.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.exception.ServicoIndisponivelException;
import com.fiap.mekano.billing.infrastructure.auth.AuthServicoRestClient.LoginServicoRequest;
import com.fiap.mekano.billing.infrastructure.auth.AuthServicoRestClient.TokenServicoResponse;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServicoTokenClienteTest {

    static final Instant INICIO = Instant.parse("2026-12-20T12:00:00Z");

    @Mock
    AuthServicoRestClient client;

    Optional<String> identificador = Optional.of("billing");
    Optional<String> segredo = Optional.of("s3gr3d0");
    Instant agora = INICIO;
    ServicoTokenCliente tokens;

    @BeforeEach
    void setUp() {
        ServicoAuthConfig config = new ServicoAuthConfig() {
            @Override
            public Optional<String> identificador() {
                return identificador;
            }

            @Override
            public Optional<String> segredo() {
                return segredo;
            }

            @Override
            public Duration margemRenovacao() {
                return Duration.ofSeconds(30);
            }
        };
        Clock relogio = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("UTC");
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return agora;
            }
        };
        tokens = new ServicoTokenCliente(client, config, new ObjectMapper(), relogio);
    }

    @Test
    void invalidarDescartaOCacheEORenovaNaProximaChamada() {
        when(client.login(any(LoginServicoRequest.class)))
                .thenReturn(new TokenServicoResponse("token-a", "Bearer", 600L))
                .thenReturn(new TokenServicoResponse("token-b", "Bearer", 600L));

        assertEquals("token-a", tokens.token());
        assertEquals("token-a", tokens.token());
        tokens.invalidar();

        assertEquals("token-b", tokens.token());
        verify(client, times(2)).login(any(LoginServicoRequest.class));
    }

    @Test
    void fazLoginComIdentificadorESegredoECacheiaAteOExp() {
        String jwt = jwt(INICIO.plusSeconds(900));
        when(client.login(new LoginServicoRequest("billing", "s3gr3d0")))
                .thenReturn(new TokenServicoResponse(jwt, "Bearer", 900L));

        assertEquals(jwt, tokens.token());
        agora = INICIO.plusSeconds(800);
        assertEquals(jwt, tokens.token());

        verify(client, times(1)).login(any());
    }

    @Test
    void renovaQuandoFaltaMenosQueAMargemParaOExp() {
        String primeiro = jwt(INICIO.plusSeconds(900));
        String segundo = jwt(INICIO.plusSeconds(1800));
        when(client.login(any())).thenReturn(new TokenServicoResponse(primeiro, "Bearer", 900L),
                new TokenServicoResponse(segundo, "Bearer", 900L));

        assertEquals(primeiro, tokens.token());
        agora = INICIO.plusSeconds(871);
        assertEquals(segundo, tokens.token());

        verify(client, times(2)).login(any());
    }

    @Test
    void semExpNoJwtUsaOExpiresInDaResposta() {
        when(client.login(any())).thenReturn(new TokenServicoResponse("opaco", "Bearer", 100L),
                new TokenServicoResponse("opaco-2", "Bearer", 100L));

        assertEquals("opaco", tokens.token());
        agora = INICIO.plusSeconds(60);
        assertEquals("opaco", tokens.token());
        agora = INICIO.plusSeconds(75);
        assertEquals("opaco-2", tokens.token());
    }

    @Test
    void semExpiresInNemExpAssumeValidadeCurta() {
        when(client.login(any())).thenReturn(new TokenServicoResponse("a.b.c", "Bearer", null),
                new TokenServicoResponse("novo", "Bearer", null));

        assertEquals("a.b.c", tokens.token());
        agora = INICIO.plusSeconds(31);
        assertEquals("novo", tokens.token());
    }

    @Test
    void loginRecusadoOuForaDoArVira503() {
        doThrow(new WebApplicationException(Response.status(401).build())).when(client).login(any());
        assertThrows(ServicoIndisponivelException.class, () -> tokens.token());

        doThrow(new ProcessingException("sem rede")).when(client).login(any());
        assertThrows(ServicoIndisponivelException.class, () -> tokens.token());
    }

    @Test
    void respostaSemAccessTokenVira503() {
        when(client.login(any())).thenReturn(new TokenServicoResponse(" ", "Bearer", 900L), null);

        assertThrows(ServicoIndisponivelException.class, () -> tokens.token());
        assertThrows(ServicoIndisponivelException.class, () -> tokens.token());
    }

    @Test
    void semCredencialConfiguradaFalhaSemChamarOLogin() {
        segredo = Optional.of(" ");

        assertThrows(IllegalStateException.class, () -> tokens.exigirConfigurado("os.gateway=rest"));
        assertThrows(IllegalStateException.class, () -> tokens.token());
        identificador = Optional.empty();
        assertThrows(IllegalStateException.class, () -> tokens.exigirConfigurado("registry.gateway=rest"));
        verifyNoInteractions(client);
    }

    private static String jwt(Instant exp) {
        Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
        return base64.encodeToString("{\"alg\":\"EdDSA\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + base64.encodeToString(("{\"exp\":" + exp.getEpochSecond() + ",\"jti\":\"" + exp + "\"}")
                .getBytes(StandardCharsets.UTF_8)) + ".assinatura";
    }
}
