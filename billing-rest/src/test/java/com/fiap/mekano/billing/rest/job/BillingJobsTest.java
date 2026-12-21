package com.fiap.mekano.billing.rest.job;

import com.fiap.mekano.billing.application.service.aviso.AvisoWhatsappService;
import com.fiap.mekano.billing.application.service.expiracao.ExpiracaoOrcamentoService;
import com.fiap.mekano.billing.application.service.outbox.OutboxRelayService;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@QuarkusTest
@ExtendWith(MockitoExtension.class)
class BillingJobsTest {

    @Mock
    ExpiracaoOrcamentoService expiracao;

    @Mock
    OutboxRelayService relay;

    @Mock
    AvisoWhatsappService avisos;

    @Test
    void cadaJobDelegaAoServicoCorrespondente() {
        BillingJobs jobs = new BillingJobs(expiracao, relay, avisos);
        when(expiracao.expirarVencidos()).thenReturn(2);
        when(relay.publicarPendentes()).thenReturn(0);
        when(avisos.processarAvisos()).thenReturn(1);

        jobs.expirarOrcamentos();
        jobs.publicarOutbox();
        jobs.enviarAvisos();

        verify(expiracao).expirarVencidos();
        verify(relay).publicarPendentes();
        verify(avisos).processarAvisos();
    }

    @Test
    void falhaDeUmJobNaoPropagaParaOAgendador() {
        BillingJobs jobs = new BillingJobs(expiracao, relay, avisos);
        when(expiracao.expirarVencidos()).thenThrow(new IllegalStateException("banco fora"));
        when(relay.publicarPendentes()).thenThrow(new IllegalStateException("fila fora"));
        when(avisos.processarAvisos()).thenThrow(new IllegalStateException("evolution fora"));

        jobs.expirarOrcamentos();
        jobs.publicarOutbox();
        jobs.enviarAvisos();
    }
}
