package com.fiap.mekano.billing.application.service.outbox;

import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import com.fiap.mekano.billing.domain.port.out.EventoPublisherPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort.EventoPendente;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Relay do outbox para {@code os-inbound.fifo} (RN-029): publica os eventos PENDING em ordem. A falha
 * incrementa as tentativas e agenda a próxima com backoff exponencial por evento; esgotadas, o evento vira
 * FAILED com alerta e métrica (RN-048). A ordem é por OS ({@code MessageGroupId = osUuid}): ao primeiro erro
 * (ou evento ainda em backoff) de uma OS, os eventos seguintes dela ficam para o próximo ciclo, enquanto as
 * demais OS seguem. Eventos FAILED saem do grupo e o alerta pede intervenção.
 */
@ApplicationScoped
public class OutboxRelayService {

    static final int LOTE_MAXIMO = 100;
    static final int MAXIMO_TENTATIVAS = 10;
    static final Duration ATRASO_BASE = Duration.ofSeconds(10);
    static final Duration ATRASO_MAXIMO = Duration.ofMinutes(10);

    private final OutboxRelayPort outbox;
    private final EventoPublisherPort publisher;
    private final AlertaFalhaPort alerta;
    private final Clock clock;

    @Inject
    public OutboxRelayService(OutboxRelayPort outbox, EventoPublisherPort publisher, AlertaFalhaPort alerta,
                              Clock clock) {
        this.outbox = outbox;
        this.publisher = publisher;
        this.alerta = alerta;
        this.clock = clock;
    }

    /** Espera antes da próxima tentativa: 10 s, 20 s, 40 s... até 10 min, conforme as tentativas já feitas. */
    static Duration atraso(int tentativasFeitas) {
        int expoente = Math.max(0, Math.min(tentativasFeitas, 20));
        Duration atraso = ATRASO_BASE.multipliedBy(1L << expoente);
        return atraso.compareTo(ATRASO_MAXIMO) > 0 ? ATRASO_MAXIMO : atraso;
    }

    @Transactional
    public int publicarPendentes() {
        List<EventoPendente> pendentes = outbox.buscarPendentesForUpdate(LOTE_MAXIMO);
        LocalDateTime agora = LocalDateTime.now(clock);
        Set<UUID> gruposInterrompidos = new HashSet<>();
        int publicados = 0;
        for (EventoPendente evento : pendentes) {
            UUID grupo = evento.osUuid() != null ? evento.osUuid() : evento.eventId();
            if (gruposInterrompidos.contains(grupo)) {
                continue;
            }
            if (evento.proximaTentativaEm() != null && evento.proximaTentativaEm().isAfter(agora)) {
                gruposInterrompidos.add(grupo);
                continue;
            }
            try {
                publisher.publicar(evento);
                outbox.marcarPublicado(evento.eventId());
                publicados++;
            } catch (RuntimeException exception) {
                gruposInterrompidos.add(grupo);
                Log.warnf("Falha ao publicar evento; grupo da OS interrompido neste ciclo: eventId=%s, "
                                + "eventType=%s, osUuid=%s, detalhe=%s",
                        evento.eventId(), evento.eventType(), evento.osUuid(), exception.getMessage());
                if (outbox.registrarFalha(evento.eventId(), exception.getClass().getSimpleName() + ": "
                        + exception.getMessage(), MAXIMO_TENTATIVAS, agora.plus(atraso(evento.tentativas())))) {
                    Log.errorf("Evento com falha definitiva no outbox: eventId=%s, eventType=%s",
                            evento.eventId(), evento.eventType());
                    alerta.falhaDefinitivaOutbox(evento.eventType());
                }
            }
        }
        return publicados;
    }
}
