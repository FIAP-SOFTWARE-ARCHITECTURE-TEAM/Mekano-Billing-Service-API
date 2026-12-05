package com.fiap.mekano.billing.infrastructure.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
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

    public OutboxEventEntity toEntity(PagamentoConfirmadoEvent evento) {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.uuid = UUID.randomUUID();
        entity.eventType = PagamentoConfirmadoEvent.class.getSimpleName();
        entity.aggregateUuid = evento.pagamentoUuid();
        entity.occurredAt = evento.confirmadoEm();
        entity.status = "PENDING";
        entity.payload = objectMapper.valueToTree(evento);
        return entity;
    }
}
