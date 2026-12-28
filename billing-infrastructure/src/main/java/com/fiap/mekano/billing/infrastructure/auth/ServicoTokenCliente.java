package com.fiap.mekano.billing.infrastructure.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.exception.ServicoIndisponivelException;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Cliente do login de serviço (RN-046, RN-063): troca o identificador e o segredo do Billing por um JWT e o
 * guarda em cache até o {@code exp} (menos a margem de renovação). Substitui o token estático. Nem o
 * segredo nem o token vão para o log.
 */
@ApplicationScoped
public class ServicoTokenCliente implements ServiceTokenProvider {

    private static final Duration VALIDADE_PADRAO = Duration.ofSeconds(60);

    private final AuthServicoRestClient client;
    private final ServicoAuthConfig config;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    private volatile TokenEmCache cache;

    /** Produção: a infraestrutura não depende do módulo de aplicação, então usa o relógio UTC do sistema. */
    @Inject
    public ServicoTokenCliente(@RestClient AuthServicoRestClient client, ServicoAuthConfig config,
                               ObjectMapper objectMapper) {
        this(client, config, objectMapper, Clock.systemUTC());
    }

    public ServicoTokenCliente(AuthServicoRestClient client, ServicoAuthConfig config,
                               ObjectMapper objectMapper, Clock clock) {
        this.client = client;
        this.config = config;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Falha cedo (na montagem do gateway REST) quando a credencial de serviço não foi configurada. */
    public void exigirConfigurado(String contexto) {
        if (valor(config.identificador()) == null || valor(config.segredo()) == null) {
            throw new IllegalStateException("mekano.auth.servico.identificador e .segredo "
                    + "(BILLING_SERVICE_ID e BILLING_SERVICE_SECRET) são obrigatórios com " + contexto);
        }
    }

    @Override
    public String token() {
        TokenEmCache atual = cache;
        if (atual != null && atual.vigente(clock.instant(), config.margemRenovacao())) {
            return atual.token();
        }
        synchronized (this) {
            atual = cache;
            if (atual == null || !atual.vigente(clock.instant(), config.margemRenovacao())) {
                atual = renovar();
                cache = atual;
            }
            return atual.token();
        }
    }

    @Override
    public synchronized void invalidar() {
        cache = null;
    }

    private TokenEmCache renovar() {
        exigirConfigurado("o login de serviço");
        AuthServicoRestClient.TokenServicoResponse resposta;
        try {
            resposta = client.login(new AuthServicoRestClient.LoginServicoRequest(
                    valor(config.identificador()), valor(config.segredo())));
        } catch (WebApplicationException exception) {
            Log.errorf("Login de serviço recusado: status=%d", exception.getResponse().getStatus());
            throw new ServicoIndisponivelException("login de serviço indisponível", exception);
        } catch (ProcessingException exception) {
            throw new ServicoIndisponivelException("login de serviço indisponível", exception);
        }
        if (resposta == null || resposta.accessToken() == null || resposta.accessToken().isBlank()) {
            throw new ServicoIndisponivelException("login de serviço sem access_token", null);
        }
        Instant agora = clock.instant();
        Instant expiracao = lerExp(resposta.accessToken());
        if (expiracao == null) {
            Duration validade = resposta.expiresIn() != null && resposta.expiresIn() > 0
                    ? Duration.ofSeconds(resposta.expiresIn()) : VALIDADE_PADRAO;
            expiracao = agora.plus(validade);
        }
        Log.infof("Token de serviço renovado: exp=%s", expiracao);
        return new TokenEmCache(resposta.accessToken(), expiracao);
    }

    /** Lê o {@code exp} do payload do JWT (sem validar a assinatura: o emissor é o login que acabamos de chamar). */
    private Instant lerExp(String jwt) {
        String[] partes = jwt.split("\\.");
        if (partes.length < 2) {
            return null;
        }
        try {
            JsonNode payload = objectMapper.readTree(Base64.getUrlDecoder().decode(partes[1]));
            return payload.hasNonNull("exp") && payload.get("exp").canConvertToLong()
                    ? Instant.ofEpochSecond(payload.get("exp").asLong()) : null;
        } catch (Exception exception) {
            return null;
        }
    }

    private static String valor(java.util.Optional<String> opcional) {
        return opcional.filter(texto -> !texto.isBlank()).orElse(null);
    }

    private record TokenEmCache(String token, Instant expiracao) {

        boolean vigente(Instant agora, Duration margem) {
            return agora.plus(margem).isBefore(expiracao);
        }
    }
}
