package com.fiap.mekano.billing.rest;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RN-063: a função de login só conhece o serviço pelo nome de SECURITY.md §1.2
 * ({@code service:billing}); outro identificador no ConfigMap gera 401 no deploy.
 */
class ConfigMapServiceIdTest {

    @Test
    void identificadorDeServicoDoConfigMapEhBilling() throws IOException {
        String configMap = Files.readString(Path.of("..", "k8s", "base", "configmap.yaml"));

        assertTrue(configMap.contains("BILLING_SERVICE_ID: \"billing\""));
    }
}
