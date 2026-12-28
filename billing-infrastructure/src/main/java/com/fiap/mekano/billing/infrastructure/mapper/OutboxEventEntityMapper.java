package com.fiap.mekano.billing.infrastructure.mapper;

import com.fiap.mekano.billing.infrastructure.observability.Rastreamento;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fiap.mekano.billing.domain.event.EventoSaida;
import com.fiap.mekano.billing.domain.event.EventosBilling;
import com.fiap.mekano.billing.infrastructure.entity.OutboxEventEntity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.UUID;

@ApplicationScoped
public class OutboxEventEntityMapper {

    private final ObjectMapper objectMapper;

    @Inject
    public OutboxEventEntityMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public OutboxEventEntity toEntity(EventoSaida evento) {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.uuid = UUID.randomUUID();
        entity.eventId = evento.eventId();
        entity.eventType = evento.eventType();
        entity.aggregateUuid = evento.aggregateUuid();
        entity.occurredAt = evento.occurredAt();
        entity.status = "PENDING";
        entity.attempts = 0;
        entity.payload = toEnvelope(evento);
        entity.traceParent = Rastreamento.traceparentAtual();
        entity.correlationId = Rastreamento.correlacaoAtual();
        return entity;
    }

    /** Envelope comum do contrato (API_CONTRACTS §6.1) com os campos do tipo. */
    ObjectNode toEnvelope(EventoSaida evento) {
        ObjectNode envelope = objectMapper.createObjectNode();
        envelope.put("eventId", evento.eventId().toString());
        envelope.put("eventType", evento.eventType());
        envelope.put("version", EventoSaida.VERSAO);
        envelope.put("osUuid", evento.osUuid().toString());
        envelope.put("occurredAt", EventosBilling.instanteUtc(evento.occurredAt()));
        evento.campos().forEach((chave, valor) -> envelope.set(chave, objectMapper.valueToTree(valor)));
        return envelope;
    }
}
