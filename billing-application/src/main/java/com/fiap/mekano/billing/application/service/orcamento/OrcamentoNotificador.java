package com.fiap.mekano.billing.application.service.orcamento;

import com.fiap.mekano.billing.application.service.aviso.AvisoWhatsappService;
import com.fiap.mekano.billing.application.service.aviso.MensagensAviso;
import com.fiap.mekano.billing.domain.event.EventoSaida;
import com.fiap.mekano.billing.domain.event.EventosBilling;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publica no outbox os eventos de orçamento e registra os avisos por WhatsApp correspondentes. Orçamento
 * sem OS (criação manual avulsa) não gera evento, pois não há OS a ligar (interpretação).
 */
@ApplicationScoped
public class OrcamentoNotificador {

    private final EventoSaidaPort outbox;
    private final AvisoWhatsappService avisos;
    private final Clock clock;

    @Inject
    public OrcamentoNotificador(EventoSaidaPort outbox, AvisoWhatsappService avisos, Clock clock) {
        this.outbox = outbox;
        this.avisos = avisos;
        this.clock = clock;
    }

    public void gerado(Orcamento orcamento, UUID substituiOrcamentoUuid) {
        if (orcamento.getOrdemServicoUuid() == null) {
            return;
        }
        EventoSaida evento = EventosBilling.orcamentoGerado(orcamento, substituiOrcamentoUuid, agora());
        outbox.registrar(evento);
        avisarCliente(evento, orcamento, MensagensAviso.ORCAMENTO_GERADO,
                MensagensAviso.orcamentoGerado(orcamento.getValorTotal().valor()));
    }

    /** Reaviso do orçamento devolvido a pendente (adendo), sem novo evento de domínio. */
    public void reavisarGerado(Orcamento orcamento, UUID eventIdOrigem) {
        avisos.avisarCliente(eventIdOrigem, MensagensAviso.ORCAMENTO_GERADO, orcamento.getOrdemServicoUuid(),
                orcamento.getClienteUuid(), MensagensAviso.orcamentoGerado(orcamento.getValorTotal().valor()));
    }

    public void aprovado(Orcamento orcamento) {
        if (orcamento.getOrdemServicoUuid() == null) {
            return;
        }
        EventoSaida evento = EventosBilling.orcamentoAprovado(orcamento, agora());
        outbox.registrar(evento);
        avisarCliente(evento, orcamento, MensagensAviso.ORCAMENTO_APROVADO, MensagensAviso.orcamentoAprovado());
    }

    public void reprovado(Orcamento orcamento) {
        if (orcamento.getOrdemServicoUuid() == null) {
            return;
        }
        outbox.registrar(EventosBilling.orcamentoReprovado(orcamento, agora()));
    }

    public void expirado(Orcamento orcamento) {
        if (orcamento.getOrdemServicoUuid() == null) {
            return;
        }
        EventoSaida evento = EventosBilling.orcamentoExpirado(orcamento, agora());
        outbox.registrar(evento);
        avisarCliente(evento, orcamento, MensagensAviso.ORCAMENTO_EXPIRADO, MensagensAviso.orcamentoExpirado());
    }

    private void avisarCliente(EventoSaida evento, Orcamento orcamento, String tipo, String texto) {
        avisos.avisarCliente(evento.eventId(), tipo, orcamento.getOrdemServicoUuid(), orcamento.getClienteUuid(),
                texto);
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }
}
