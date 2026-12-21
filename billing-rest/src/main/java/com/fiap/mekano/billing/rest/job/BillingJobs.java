package com.fiap.mekano.billing.rest.job;

import com.fiap.mekano.billing.application.service.aviso.AvisoWhatsappService;
import com.fiap.mekano.billing.application.service.expiracao.ExpiracaoOrcamentoService;
import com.fiap.mekano.billing.application.service.outbox.OutboxRelayService;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Jobs periódicos do Billing: expiração em 72 h (RN-017), relay do outbox (RN-029) e envio/reenvio dos avisos
 * por WhatsApp (RN-028). Desligados nos testes ({@code quarkus.scheduler.enabled=false}); a periodicidade é
 * configurável (decisão técnica).
 */
@ApplicationScoped
public class BillingJobs {

    private final ExpiracaoOrcamentoService expiracao;
    private final OutboxRelayService relay;
    private final AvisoWhatsappService avisos;

    @Inject
    public BillingJobs(ExpiracaoOrcamentoService expiracao, OutboxRelayService relay, AvisoWhatsappService avisos) {
        this.expiracao = expiracao;
        this.relay = relay;
        this.avisos = avisos;
    }

    @Scheduled(every = "${mekano.jobs.expiracao.intervalo:1m}", identity = "expiracao-orcamentos",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void expirarOrcamentos() {
        executar("expiração de orçamentos", expiracao::expirarVencidos);
    }

    @Scheduled(every = "${mekano.jobs.outbox.intervalo:5s}", identity = "relay-outbox",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void publicarOutbox() {
        executar("relay do outbox", relay::publicarPendentes);
    }

    @Scheduled(every = "${mekano.jobs.avisos.intervalo:10s}", identity = "avisos-whatsapp",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void enviarAvisos() {
        executar("avisos por WhatsApp", avisos::processarAvisos);
    }

    private void executar(String nome, java.util.function.IntSupplier tarefa) {
        try {
            int total = tarefa.getAsInt();
            if (total > 0) {
                Log.infof("Job %s: %d item(ns) tratado(s)", nome, total);
            }
        } catch (RuntimeException exception) {
            Log.errorf(exception, "Falha no job %s", nome);
        }
    }
}
