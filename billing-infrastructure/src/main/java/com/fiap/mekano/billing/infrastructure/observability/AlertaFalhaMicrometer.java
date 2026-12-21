package com.fiap.mekano.billing.infrastructure.observability;

import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Métricas de falha definitiva (RN-048), expostas em {@code /q/metrics}. O alerta no Prometheus/Grafana
 * (regra sobre estes contadores) é configurado na task de observabilidade (RN-056-7).
 */
@ApplicationScoped
public class AlertaFalhaMicrometer implements AlertaFalhaPort {

    private final MeterRegistry registry;

    @Inject
    public AlertaFalhaMicrometer(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void falhaDefinitivaAviso(String tipoAviso) {
        registry.counter("billing_aviso_falha_definitiva_total", "tipo", tipoAviso).increment();
    }

    @Override
    public void falhaDefinitivaOutbox(String eventType) {
        registry.counter("billing_outbox_falha_definitiva_total", "evento", eventType).increment();
    }

    @Override
    public void mensagemInvalida(String motivo) {
        registry.counter("billing_mensagem_invalida_total").increment();
    }

    @Override
    public void estornoManualPendente(String ordemServicoUuid) {
        registry.counter("billing_estorno_manual_pendente_total").increment();
    }
}
