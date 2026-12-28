package com.fiap.mekano.billing.rest.security;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import org.jboss.logging.MDC;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.ext.Provider;

/** Le (ou gera) o {@code X-Correlation-Id}, poe no MDC dos logs JSON e devolve na resposta (RN-056). */
@Provider
@PreMatching
public class CorrelationIdFilter implements ContainerRequestFilter, ContainerResponseFilter {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    private static final String PROPRIEDADE = CorrelationIdFilter.class.getName() + ".id";
    private static final Pattern VALIDO = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    @Override
    public void filter(ContainerRequestContext requisicao) throws IOException {
        String recebido = requisicao.getHeaderString(HEADER);
        String id = recebido != null && VALIDO.matcher(recebido).matches()
                ? recebido
                : UUID.randomUUID().toString();
        requisicao.setProperty(PROPRIEDADE, id);
        MDC.put(MDC_KEY, id);
    }

    @Override
    public void filter(ContainerRequestContext requisicao, ContainerResponseContext resposta) throws IOException {
        Object id = requisicao.getProperty(PROPRIEDADE);
        if (id != null) {
            resposta.getHeaders().putSingle(HEADER, id.toString());
        }
        MDC.remove(MDC_KEY);
    }
}
