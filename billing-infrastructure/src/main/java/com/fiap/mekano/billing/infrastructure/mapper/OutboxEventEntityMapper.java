package com.fiap.mekano.billing.infrastructure.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
        entity.payload = toPayload(evento);
        return entity;
    }

    private ObjectNode toPayload(PagamentoConfirmadoEvent evento) {
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("pagamentoUuid", evento.pagamentoUuid().toString());
        payload.put("orcamentoUuid", evento.orcamentoUuid().toString());
        if (evento.ordemServicoUuid() != null) {
            payload.put("ordemServicoUuid", evento.ordemServicoUuid().toString());
        }
        payload.put("referenciaExterna", evento.referenciaExterna());
        payload.put("valor", evento.valor().valor());
        payload.put("confirmadoEm", evento.confirmadoEm().toString());
        return payload;
    }
}
