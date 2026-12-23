package com.fiap.mekano.billing.rest.messaging;

import java.util.HashMap;
import java.util.Map;
import com.fiap.mekano.billing.infrastructure.observability.Rastreamento;
import com.fiap.mekano.billing.application.service.evento.MensagemInvalidaException;
import com.fiap.mekano.billing.application.service.evento.ProcessadorEventosOs;
import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.util.Optional;

/**
 * Consumidor de {@code billing-os-events.fifo} (RN-029, RN-047). Mensagem inválida vai direto à DLQ, com
 * registro e sem novas entregas; falha transitória deixa a mensagem na fila para reentrega. Desligado por
 * padrão ({@code mekano.messaging.consumer.enabled=false}); ligado onde a fila existe.
 */
@ApplicationScoped
public class SqsOsEventPoller {

    @ConfigProperty(name = "mekano.messaging.consumer.enabled", defaultValue = "false")
    boolean habilitado;

    @ConfigProperty(name = "mekano.messaging.billing-queue-url")
    Optional<String> queueUrl;

    @ConfigProperty(name = "mekano.messaging.billing-dlq-url")
    Optional<String> dlqUrl;

    private final Instance<SqsClient> sqs;
    private final ProcessadorEventosOs processador;
    private final AlertaFalhaPort alerta;

    @Inject
    public SqsOsEventPoller(Instance<SqsClient> sqs, ProcessadorEventosOs processador, AlertaFalhaPort alerta) {
        this.sqs = sqs;
        this.processador = processador;
        this.alerta = alerta;
    }

    @Scheduled(every = "${mekano.messaging.consumer.intervalo:5s}", identity = "consumidor-eventos-os",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void consultarFila() {
        if (!habilitado) {
            return;
        }
        String url = queueUrl.filter(valor -> !valor.isBlank()).orElse(null);
        if (url == null) {
            Log.error("Consumidor habilitado sem mekano.messaging.billing-queue-url (BILLING_OS_EVENTS_QUEUE_URL)");
            return;
        }
        try {
            SqsClient cliente = sqs.get();
            for (Message mensagem : cliente.receiveMessage(ReceiveMessageRequest.builder()
                    .queueUrl(url).maxNumberOfMessages(10).waitTimeSeconds(1)
                    .messageSystemAttributeNames(MessageSystemAttributeName.MESSAGE_GROUP_ID)
                    .messageAttributeNames("All")
                    .build()).messages()) {
                boolean tratada = Rastreamento.consumir("billing-os-events", atributosDe(mensagem),
                        mensagem.body(), mensagem.messageId(), () -> tratar(cliente, url, mensagem));
                if (!tratada) {
                    // Falha transitória: segue a ordem por OS (FIFO) e deixa o restante do lote para a reentrega.
                    break;
                }
            }
        } catch (RuntimeException exception) {
            Log.errorf(exception, "Falha ao consultar a fila do Billing");
        }
    }

    private static Map<String, String> atributosDe(Message mensagem) {
        Map<String, String> atributos = new HashMap<>();
        mensagem.messageAttributes().forEach((nome, valor) -> {
            if (valor.stringValue() != null) {
                atributos.put(nome, valor.stringValue());
            }
        });
        return atributos;
    }

    /** @return {@code false} em falha transitória, para o chamador interromper o lote */
    boolean tratar(SqsClient cliente, String url, Message mensagem) {
        try {
            processador.processar(mensagem.body());
            apagar(cliente, url, mensagem);
            return true;
        } catch (MensagemInvalidaException exception) {
            Log.errorf("Mensagem inválida enviada à DLQ sem reentrega: messageId=%s, motivo=%s",
                    mensagem.messageId(), exception.getMessage());
            alerta.mensagemInvalida(exception.getMessage());
            enviarParaDlq(cliente, mensagem);
            apagar(cliente, url, mensagem);
            return true;
        } catch (RuntimeException exception) {
            Log.warnf("Falha transitória ao processar a mensagem; ela será reentregue: messageId=%s, detalhe=%s",
                    mensagem.messageId(), exception.getMessage());
            return false;
        }
    }

    private void enviarParaDlq(SqsClient cliente, Message mensagem) {
        String url = dlqUrl.filter(valor -> !valor.isBlank()).orElseThrow(() -> new IllegalStateException(
                "mekano.messaging.billing-dlq-url (BILLING_OS_EVENTS_DLQ_URL) não configurada"));
        SendMessageRequest.Builder pedido = SendMessageRequest.builder().queueUrl(url).messageBody(mensagem.body());
        String grupo = mensagem.attributes().getOrDefault(
                MessageSystemAttributeName.MESSAGE_GROUP_ID, "invalida");
        pedido.messageGroupId(grupo).messageDeduplicationId(mensagem.messageId());
        cliente.sendMessage(pedido.build());
    }

    private void apagar(SqsClient cliente, String url, Message mensagem) {
        cliente.deleteMessage(DeleteMessageRequest.builder()
                .queueUrl(url).receiptHandle(mensagem.receiptHandle()).build());
    }
}
