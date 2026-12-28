package com.fiap.mekano.billing.domain.port.out;

import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort.EventoPendente;

/** Publica o envelope na fila os-inbound.fifo (MessageGroupId = osUuid, deduplicação = eventId). */
public interface EventoPublisherPort {

    void publicar(EventoPendente evento);
}
