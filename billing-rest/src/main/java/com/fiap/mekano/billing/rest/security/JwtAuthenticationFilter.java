package com.fiap.mekano.billing.rest.security;

import com.fiap.mekano.billing.domain.exception.DomainException;
import io.quarkus.logging.Log;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import java.lang.reflect.Method;

/**
 * Autenticação e autorização por perfil (RN-046, SECURITY.md §2.2): todo endpoint exige JWT, exceto os
 * {@link Publico} e {@code /q/**} (health e OpenAPI, abertos às sondas do Kubernetes). O endpoint precisa
 * declarar {@link Perfis}; sem declaração a resposta é 403.
 */
@ApplicationScoped
public class JwtAuthenticationFilter {

    private final JwtValidator validator;
    private final ContextoSeguranca contexto;

    @Inject
    public JwtAuthenticationFilter(JwtValidator validator, ContextoSeguranca contexto) {
        this.validator = validator;
        this.contexto = contexto;
    }

    @ServerRequestFilter(priority = Priorities.AUTHENTICATION)
    public Response autenticar(ContainerRequestContext requisicao, ResourceInfo recurso) {
        if (recurso == null || recurso.getResourceMethod() == null) {
            return null;
        }
        Method metodo = recurso.getResourceMethod();
        Class<?> classe = recurso.getResourceClass();
        if (metodo.isAnnotationPresent(Publico.class) || classe.isAnnotationPresent(Publico.class)) {
            return null;
        }
        try {
            Identidade identidade = validator.validar(lerBearer(requisicao.getHeaderString(HttpHeaders.AUTHORIZATION)));
            Perfis perfis = metodo.isAnnotationPresent(Perfis.class)
                    ? metodo.getAnnotation(Perfis.class) : classe.getAnnotation(Perfis.class);
            if (perfis == null || !identidade.permite(perfis.value())) {
                Log.warnf("Acesso negado: endpoint=%s.%s", classe.getSimpleName(), metodo.getName());
                return resposta(403, "Acesso negado", "perfil sem permissão para este recurso", requisicao);
            }
            contexto.definir(identidade);
            return null;
        } catch (DomainException exception) {
            return resposta(401, "Nao autenticado", exception.getMessage(), requisicao);
        }
    }

    private static String lerBearer(String autorizacao) {
        if (autorizacao == null || autorizacao.length() < 8
                || !autorizacao.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        return autorizacao.substring(7).strip();
    }

    private static Response resposta(int status, String titulo, String detalhe, ContainerRequestContext requisicao) {
        Response.ResponseBuilder resposta = Response.status(status)
                .type("application/problem+json")
                .entity(new com.fiap.mekano.billing.rest.api.exception.ProblemDetails(
                        "about:blank", titulo, status, detalhe, requisicao.getUriInfo().getRequestUri().getPath()));
        if (status == 401) {
            resposta.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        return resposta.build();
    }
}
