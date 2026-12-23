package com.fiap.mekano.billing.rest.messaging;

import com.fiap.mekano.billing.application.service.evento.MensagemInvalidaException;
import com.fiap.mekano.billing.application.service.evento.ProcessadorEventosOs;
import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@QuarkusTest
@ExtendWith(MockitoExtension.class)
class SqsOsEventPollerTest {

    @Mock
    Instance<SqsClient> instancia;

    @Mock
    SqsClient sqs;

    @Mock
    ProcessadorEventosOs processador;

    @Mock
    AlertaFalhaPort alerta;

    SqsOsEventPoller poller;

    @BeforeEach
    void setUp() {
        poller = new SqsOsEventPoller(instancia, processador, alerta);
        poller.habilitado = true;
        poller.queueUrl = Optional.of("https://sqs/billing-os-events.fifo");
        poller.dlqUrl = Optional.of("https://sqs/billing-os-events-dlq.fifo");
    }

    @Test
    void desabilitadoOuSemUrlNaoConsultaAFila() {
        poller.habilitado = false;
        poller.consultarFila();
        poller.habilitado = true;
        poller.queueUrl = Optional.of(" ");
        poller.consultarFila();

        verifyNoInteractions(instancia, processador);
    }

    @Test
    void mensagemProcessadaComSucessoEApagada() {
        when(instancia.get()).thenReturn(sqs);
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(ReceiveMessageResponse.builder()
                .messages(Message.builder().messageId("m1").body("{ok}").receiptHandle("rh1").build()).build());

        poller.consultarFila();

        verify(processador).processar("{ok}");
        ArgumentCaptor<DeleteMessageRequest> apagar = ArgumentCaptor.forClass(DeleteMessageRequest.class);
        verify(sqs).deleteMessage(apagar.capture());
        assertEquals("rh1", apagar.getValue().receiptHandle());
        verify(sqs, never()).sendMessage(any(SendMessageRequest.class));
    }

    @Test
    void mensagemInvalidaVaiParaADlqEhApagadaEGeraAlerta() {
        when(instancia.get()).thenReturn(sqs);
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(ReceiveMessageResponse.builder()
                .messages(Message.builder().messageId("m2").body("lixo").receiptHandle("rh2").build()).build());
        doThrow(new MensagemInvalidaException("JSON ilegível")).when(processador).processar("lixo");

        poller.consultarFila();

        ArgumentCaptor<SendMessageRequest> dlq = ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqs).sendMessage(dlq.capture());
        assertEquals("https://sqs/billing-os-events-dlq.fifo", dlq.getValue().queueUrl());
        assertEquals("lixo", dlq.getValue().messageBody());
        verify(alerta).mensagemInvalida("JSON ilegível");
        verify(sqs).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void falhaTransitoriaDeixaAMensagemNaFilaParaReentrega() {
        when(instancia.get()).thenReturn(sqs);
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(ReceiveMessageResponse.builder()
                .messages(Message.builder().messageId("m3").body("{x}").receiptHandle("rh3").build()).build());
        doThrow(new IllegalStateException("banco fora")).when(processador).processar("{x}");

        poller.consultarFila();

        verify(sqs, never()).deleteMessage(any(DeleteMessageRequest.class));
        verify(sqs, never()).sendMessage(any(SendMessageRequest.class));
        verifyNoInteractions(alerta);
    }

    @Test
    void pedeOMessageGroupIdNoReceiveMessage() {
        when(instancia.get()).thenReturn(sqs);
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(ReceiveMessageResponse.builder().messages(List.of()).build());

        poller.consultarFila();

        ArgumentCaptor<ReceiveMessageRequest> pedido = ArgumentCaptor.forClass(ReceiveMessageRequest.class);
        verify(sqs).receiveMessage(pedido.capture());
        assertEquals(List.of(MessageSystemAttributeName.MESSAGE_GROUP_ID), pedido.getValue().messageSystemAttributeNames());
    }

    @Test
    void primeiraFalhaTransitoriaInterrompeOLoteEPreservaAOrdemDasProximas() {
        when(instancia.get()).thenReturn(sqs);
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(ReceiveMessageResponse.builder()
                .messages(Message.builder().messageId("a").body("{a}").receiptHandle("ra").build(),
                        Message.builder().messageId("b").body("{b}").receiptHandle("rb").build(),
                        Message.builder().messageId("c").body("{c}").receiptHandle("rc").build()).build());
        // lenient: o stub de "{b}" convive com a chamada de "{a}" (argumentos diferentes) sem falhar o strict stubs
        lenient().doThrow(new IllegalStateException("banco fora")).when(processador).processar("{b}");

        poller.consultarFila();

        verify(processador).processar("{a}");
        verify(processador).processar("{b}");
        verify(processador, never()).processar("{c}");
        ArgumentCaptor<DeleteMessageRequest> apagadas = ArgumentCaptor.forClass(DeleteMessageRequest.class);
        verify(sqs).deleteMessage(apagadas.capture());
        assertEquals("ra", apagadas.getValue().receiptHandle());
    }

    @Test
    void erroAoConsultarAFilaNaoPropaga() {
        when(instancia.get()).thenReturn(sqs);
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenThrow(new IllegalStateException("sem rede"));

        poller.consultarFila();
    }
}
