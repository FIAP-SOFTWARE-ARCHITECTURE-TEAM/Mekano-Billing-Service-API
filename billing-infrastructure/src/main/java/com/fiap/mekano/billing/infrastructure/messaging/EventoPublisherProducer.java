package com.fiap.mekano.billing.infrastructure.messaging;

import com.fiap.mekano.billing.domain.port.out.EventoPublisherPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.util.Optional;

@ApplicationScoped
public class EventoPublisherProducer {

    @ConfigProperty(name = "mekano.messaging.publisher", defaultValue = "log")
    String modo;

    @ConfigProperty(name = "mekano.messaging.os-inbound-queue-url")
    Optional<String> queueUrl;

    @Inject
    Instance<SqsClient> sqs;

    @Produces
    @ApplicationScoped
    public EventoPublisherPort eventoPublisher() {
        if (!"sqs".equalsIgnoreCase(modo)) {
            return new LogEventoPublisher();
        }
        String url = queueUrl.filter(valor -> !valor.isBlank()).orElseThrow(() -> new IllegalStateException(
                "mekano.messaging.os-inbound-queue-url (OS_INBOUND_QUEUE_URL) é obrigatório com publisher=sqs"));
        return new SqsEventoPublisher(sqs.get(), url);
    }
}
