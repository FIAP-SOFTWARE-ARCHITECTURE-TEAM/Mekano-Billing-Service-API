package com.fiap.mekano.billing.rest.messaging;

import com.fiap.mekano.billing.application.service.evento.ProcessadorEventosOs;
import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import jakarta.enterprise.inject.Instance;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

/**
 * Entrega uma mensagem da fila {@code billing-os-events.fifo} pelo {@link SqsOsEventPoller} real, com o cliente
 * SQS simulado e o processador da aplicação (mesmo mecanismo do {@code SqsOsEventPollerTest}).
 */
public final class FilaOsSimulada {

    public enum Destino { CONSUMIDA, FILA_DE_ERROS, DEVOLVIDA_A_FILA }

    private FilaOsSimulada() {
    }

    @SuppressWarnings("unchecked")
    public static Destino entregar(ProcessadorEventosOs processador, AlertaFalhaPort alerta, String corpo) {
        SqsClient sqs = mock(SqsClient.class);
        Instance<SqsClient> instancia = mock(Instance.class);
        when(instancia.get()).thenReturn(sqs);
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(ReceiveMessageResponse.builder()
                .messages(Message.builder().messageId(UUID.randomUUID().toString()).body(corpo)
                        .receiptHandle("rh").build())
                .build());

        SqsOsEventPoller poller = new SqsOsEventPoller(instancia, processador, alerta);
        poller.habilitado = true;
        poller.queueUrl = Optional.of("https://sqs/billing-os-events.fifo");
        poller.dlqUrl = Optional.of("https://sqs/billing-os-events-dlq.fifo");
        poller.consultarFila();

        var chamadas = mockingDetails(sqs).getInvocations();
        if (chamadas.stream().anyMatch(c -> c.getArguments()[0] instanceof SendMessageRequest)) {
            return Destino.FILA_DE_ERROS;
        }
        return chamadas.stream().anyMatch(c -> c.getArguments()[0] instanceof DeleteMessageRequest)
                ? Destino.CONSUMIDA : Destino.DEVOLVIDA_A_FILA;
    }
}
