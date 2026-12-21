package com.fiap.mekano.billing.application.service.evento;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.domain.exception.DomainException;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.UUID;

/**
 * Consumidor dos eventos da OS em {@code billing-os-events.fifo} (RN-029, RN-047). Valida o envelope,
 * ignora tipos desconhecidos e delega ao tratador transacional, que grava {@code processed_events} na
 * mesma transação da mudança de negócio (idempotência por eventId).
 */
@ApplicationScoped
public class ProcessadorEventosOs {

    public static final String DIAGNOSTICO_FINALIZADO = "DiagnosticoFinalizado";
    public static final String OS_FINALIZADA = "OSFinalizada";
    public static final String OS_CANCELADA = "OSCancelada";
    public static final String REFAZER_ORCAMENTO = "RefazerOrcamentoSolicitado";

    private final ObjectMapper objectMapper;
    private final TratadorEventosOs tratador;
    private final CobrancaFalhaService cobrancaFalha;

    @Inject
    public ProcessadorEventosOs(ObjectMapper objectMapper, TratadorEventosOs tratador,
                                CobrancaFalhaService cobrancaFalha) {
        this.objectMapper = objectMapper;
        this.tratador = tratador;
        this.cobrancaFalha = cobrancaFalha;
    }

    /**
     * @throws MensagemInvalidaException mensagem inválida ou regra violada: não adianta reentregar (DLQ)
     * @throws RuntimeException          falha transitória: a mensagem deve ser reentregue
     */
    public void processar(String mensagem) {
        JsonNode corpo = lerJson(mensagem);
        UUID eventId = uuidObrigatorio(corpo, "eventId");
        UUID osUuid = uuidObrigatorio(corpo, "osUuid");
        String tipo = corpo.path("eventType").asText("");
        if (tipo.isBlank()) {
            throw new MensagemInvalidaException("eventType ausente");
        }
        try {
            switch (tipo) {
                case DIAGNOSTICO_FINALIZADO -> tratador.diagnosticoFinalizado(eventId, osUuid, corpo);
                case OS_FINALIZADA -> {
                    List<UUID> pedidos = tratador.osFinalizada(eventId, osUuid, corpo);
                    cobrancaFalha.verificar(osUuid, pedidos);
                }
                case OS_CANCELADA -> tratador.osCancelada(eventId, osUuid);
                case REFAZER_ORCAMENTO -> tratador.refazerOrcamento(eventId, osUuid, corpo);
                default -> Log.infof("Evento ignorado (tipo desconhecido): eventType=%s, eventId=%s", tipo, eventId);
            }
        } catch (DomainException exception) {
            Log.warnf("Evento recusado por regra de negócio: eventType=%s, eventId=%s, detalhe=%s",
                    tipo, eventId, exception.getMessage());
            throw new MensagemInvalidaException("regra de negócio violada: " + exception.getMessage(), exception);
        }
    }

    private JsonNode lerJson(String mensagem) {
        if (mensagem == null || mensagem.isBlank()) {
            throw new MensagemInvalidaException("mensagem vazia");
        }
        try {
            JsonNode no = objectMapper.readTree(mensagem);
            if (no == null || !no.isObject()) {
                throw new MensagemInvalidaException("mensagem não é um objeto JSON");
            }
            return no;
        } catch (JsonProcessingException exception) {
            throw new MensagemInvalidaException("JSON ilegível", exception);
        }
    }

    static UUID uuidObrigatorio(JsonNode corpo, String campo) {
        String valor = corpo.path(campo).asText("");
        if (valor.isBlank()) {
            throw new MensagemInvalidaException(campo + " ausente");
        }
        try {
            return UUID.fromString(valor);
        } catch (IllegalArgumentException exception) {
            throw new MensagemInvalidaException(campo + " inválido", exception);
        }
    }
}
