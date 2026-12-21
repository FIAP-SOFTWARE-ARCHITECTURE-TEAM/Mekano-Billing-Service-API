package com.fiap.mekano.billing.rest.messaging;

import com.fiap.mekano.billing.application.service.aviso.AvisoConfig;
import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.regex.Pattern;

/**
 * Valida na inicialização o número da recepção (10 ou 11 dígitos, DDD, sem DDI): fora do formato é erro de
 * configuração do Billing (RN-061, proposto). Com a Evolution API real, o número é obrigatório.
 */
@ApplicationScoped
public class AvisoConfigValidator {

    private static final Pattern FORMATO = Pattern.compile("^[0-9]{10,11}$");

    @Inject
    AvisoConfig config;

    @ConfigProperty(name = "mekano.evolution.gateway", defaultValue = "fake")
    String gateway;

    void validar(@Observes StartupEvent evento) {
        var numero = config.numeroRecepcao().filter(valor -> !valor.isBlank());
        if (numero.isEmpty()) {
            if ("evolution".equalsIgnoreCase(gateway)) {
                throw new IllegalStateException(
                        "mekano.aviso.numero-recepcao (BILLING_NUMERO_RECEPCAO) é obrigatório com a Evolution API");
            }
            Log.warn("Número da recepção não configurado: avisos à recepção falharão até configurá-lo");
            return;
        }
        if (!FORMATO.matcher(numero.get()).matches()) {
            throw new IllegalStateException(
                    "mekano.aviso.numero-recepcao deve ter 10 ou 11 dígitos, com DDD e sem DDI");
        }
    }
}
