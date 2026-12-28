package com.fiap.mekano.billing.application.service.evento;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.exception.DomainException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProcessadorEventosOsTest {

    @Mock
    TratadorEventosOs tratador;

    @Mock
    CobrancaFalhaService cobrancaFalha;

    ProcessadorEventosOs processador;
    UUID eventId = UUID.randomUUID();
    UUID os = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        processador = new ProcessadorEventosOs(new ObjectMapper(), tratador, cobrancaFalha);
    }

    @Test
    void despachaCadaTipoParaOTratadorCerto() {
        processador.processar(json("DiagnosticoFinalizado"));
        verify(tratador).diagnosticoFinalizado(eq(eventId), eq(os), any(JsonNode.class));

        UUID pedido = UUID.randomUUID();
        when(tratador.osFinalizada(eq(eventId), eq(os), any(JsonNode.class))).thenReturn(List.of(pedido));
        processador.processar(json("OSFinalizada"));
        verify(cobrancaFalha).verificar(os, List.of(pedido));

        processador.processar(json("OSCancelada"));
        verify(tratador).osCancelada(eventId, os);

        processador.processar(json("RefazerOrcamentoSolicitado"));
        verify(tratador).refazerOrcamento(eq(eventId), eq(os), any(JsonNode.class));
    }

    @Test
    void tipoDesconhecidoEIgnorado() {
        processador.processar(json("EventoQualquer"));

        verifyNoInteractions(tratador, cobrancaFalha);
    }

    @Test
    void mensagemMalFormadaVaiParaDlq() {
        assertThrows(MensagemInvalidaException.class, () -> processador.processar(null));
        assertThrows(MensagemInvalidaException.class, () -> processador.processar(" "));
        assertThrows(MensagemInvalidaException.class, () -> processador.processar("{nao-json"));
        assertThrows(MensagemInvalidaException.class, () -> processador.processar("[1,2]"));
        assertThrows(MensagemInvalidaException.class, () -> processador.processar(
                "{\"osUuid\":\"" + os + "\",\"eventType\":\"OSCancelada\"}"));
        assertThrows(MensagemInvalidaException.class, () -> processador.processar(
                "{\"eventId\":\"nao-uuid\",\"osUuid\":\"" + os + "\",\"eventType\":\"OSCancelada\"}"));
        assertThrows(MensagemInvalidaException.class, () -> processador.processar(
                "{\"eventId\":\"" + eventId + "\",\"osUuid\":\"" + os + "\"}"));
        verifyNoInteractions(tratador);
    }

    @Test
    void regraDeNegocioViolada409ViraMensagemInvalida() {
        doThrow(new DomainException(409, "a OS já possui orçamento vigente")).when(tratador)
                .diagnosticoFinalizado(eq(eventId), eq(os), any(JsonNode.class));

        assertThrows(MensagemInvalidaException.class, () -> processador.processar(json("DiagnosticoFinalizado")));
    }

    @Test
    void falhaTransitoriaPropagaParaReentrega() {
        doThrow(new IllegalStateException("banco indisponível")).when(tratador).osCancelada(eventId, os);

        assertThrows(IllegalStateException.class, () -> processador.processar(json("OSCancelada")));
    }

    private String json(String tipo) {
        return "{\"eventId\":\"" + eventId + "\",\"osUuid\":\"" + os + "\",\"eventType\":\"" + tipo + "\"}";
    }
}
