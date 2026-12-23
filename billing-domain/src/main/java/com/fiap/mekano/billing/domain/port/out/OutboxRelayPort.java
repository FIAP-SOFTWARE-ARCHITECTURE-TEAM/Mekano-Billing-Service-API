package com.fiap.mekano.billing.domain.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Leitura e marcação do outbox pelo relay (RN-029, RN-048). */
public interface OutboxRelayPort {

    /**
     * @param proximaTentativaEm instante (UTC) a partir do qual o evento pode ser republicado depois de uma
     *                           falha; {@code null} quando elegível de imediato
     */
    record EventoPendente(UUID eventId, String eventType, UUID osUuid, String envelopeJson, int tentativas,
                          LocalDateTime proximaTentativaEm, String traceparent, String correlationId) {

        public EventoPendente(UUID eventId, String eventType, UUID osUuid, String envelopeJson, int tentativas,
                              LocalDateTime proximaTentativaEm) {
            this(eventId, eventType, osUuid, envelopeJson, tentativas, proximaTentativaEm, null, null);
        }

        public EventoPendente(UUID eventId, String eventType, UUID osUuid, String envelopeJson, int tentativas) {
            this(eventId, eventType, osUuid, envelopeJson, tentativas, null);
        }
    }

    /**
     * Eventos PENDING mais antigos primeiro, bloqueados (SKIP LOCKED) para o relay corrente. Inclui os que
     * ainda estão em backoff: quem decide o que publicar é o relay, que precisa saber deles para não furar a
     * ordem por OS.
     */
    List<EventoPendente> buscarPendentesForUpdate(int limite);

    void marcarPublicado(UUID eventId);

    /**
     * Incrementa as tentativas e agenda a próxima ({@code proximaTentativaEm}); ao atingir o máximo, o evento
     * vira FAILED (alerta e métrica, RN-048).
     */
    boolean registrarFalha(UUID eventId, String erro, int maximoTentativas, LocalDateTime proximaTentativaEm);
}
