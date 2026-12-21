package com.fiap.mekano.billing.infrastructure.messaging;

import com.fiap.mekano.billing.domain.port.out.EventoPublisherPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort.EventoPendente;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.util.Map;

/**
 * Publica o envelope em {@code os-inbound.fifo}: {@code MessageGroupId = osUuid} (ordem por OS) e
 * {@code MessageDeduplicationId = eventId}; o atributo {@code eventType} serve aos filtros (API_CONTRACTS §6.1).
 */
public class SqsEventoPublisher implements EventoPublisherPort {

    private final SqsClient sqs;
    private final String queueUrl;

    public SqsEventoPublisher(SqsClient sqs, String queueUrl) {
        this.sqs = sqs;
        this.queueUrl = queueUrl;
    }

    @Override
    public void publicar(EventoPendente evento) {
        if (evento.osUuid() == null) {
            throw new IllegalStateException("evento sem osUuid não pode ser publicado: " + evento.eventId());
        }
        sqs.sendMessage(SendMessageRequest.builder()
                .queueUrl(queueUrl)
                .messageBody(evento.envelopeJson())
                .messageGroupId(evento.osUuid().toString())
                .messageDeduplicationId(evento.eventId().toString())
                .messageAttributes(Map.of("eventType", MessageAttributeValue.builder()
                        .dataType("String").stringValue(evento.eventType()).build()))
                .build());
    }
}
