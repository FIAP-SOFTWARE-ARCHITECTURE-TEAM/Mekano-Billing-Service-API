package com.fiap.mekano.billing.infrastructure.messaging;

import com.fiap.mekano.billing.domain.port.out.EventoPublisherPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort.EventoPendente;
import io.quarkus.logging.Log;

/** Publicador local (sem SQS): só registra em log; não envia nada a nenhuma fila. */
public class LogEventoPublisher implements EventoPublisherPort {

    @Override
    public void publicar(EventoPendente evento) {
        Log.infof("Evento publicado (modo local, sem fila): eventType=%s, eventId=%s, osUuid=%s",
                evento.eventType(), evento.eventId(), evento.osUuid());
    }
}
