package com.fiap.mekano.billing.domain.event;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.ValidacaoException;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Evento do Billing destinado à fila de entrada da OS (API_CONTRACTS §6.1 e §6.3). O envelope comum
 * (eventId, eventType, version, osUuid, occurredAt) é montado na publicação; aqui ficam os campos do tipo.
 */
public record EventoSaida(
        UUID eventId,
        String eventType,
        UUID osUuid,
        UUID aggregateUuid,
        LocalDateTime occurredAt,
        Map<String, Object> campos
) {

    public static final String VERSAO = "1.0";

    public EventoSaida {
        if (eventId == null || eventType == null || eventType.isBlank() || osUuid == null
                || aggregateUuid == null || occurredAt == null) {
            throw new ValidacaoException("eventId, eventType, osUuid, aggregateUuid e occurredAt são obrigatórios");
        }
        campos = campos == null ? Map.of() : Map.copyOf(campos);
    }
}
