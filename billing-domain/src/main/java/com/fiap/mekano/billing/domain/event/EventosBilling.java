package com.fiap.mekano.billing.domain.event;

import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Fábrica dos eventos publicados pelo Billing (API_CONTRACTS §6.3). */
public final class EventosBilling {

    public static final String ORCAMENTO_GERADO = "OrcamentoGerado";
    public static final String ORCAMENTO_APROVADO = "OrcamentoAprovado";
    public static final String ORCAMENTO_REPROVADO = "OrcamentoReprovado";
    public static final String ORCAMENTO_EXPIRADO = "OrcamentoExpirado";
    public static final String PAGAMENTO_CONFIRMADO = "PagamentoConfirmado";
    public static final String PAGAMENTO_ESTORNADO = "PagamentoEstornado";
    public static final String COBRANCA_FALHOU = "CobrancaFalhou";

    private static final DateTimeFormatter FORMATO_INSTANTE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);

    private EventosBilling() {
    }

    public static EventoSaida orcamentoGerado(Orcamento orcamento, UUID substituiOrcamentoUuid,
                                              LocalDateTime agora) {
        Map<String, Object> campos = camposOrcamento(orcamento);
        campos.put("valorTotal", orcamento.getValorTotal().valor());
        campos.put("itens", itens(orcamento));
        campos.put("expiraEm", instanteUtc(orcamento.getExpiraEm()));
        if (substituiOrcamentoUuid != null) {
            campos.put("substituiOrcamentoUuid", substituiOrcamentoUuid.toString());
        }
        return evento(ORCAMENTO_GERADO, orcamento, campos, agora);
    }

    public static EventoSaida orcamentoAprovado(Orcamento orcamento, LocalDateTime agora) {
        return evento(ORCAMENTO_APROVADO, orcamento, camposOrcamento(orcamento), agora);
    }

    public static EventoSaida orcamentoReprovado(Orcamento orcamento, LocalDateTime agora) {
        Map<String, Object> campos = camposOrcamento(orcamento);
        if (orcamento.getMotivoReprovacao() != null) {
            campos.put("motivo", orcamento.getMotivoReprovacao());
        }
        return evento(ORCAMENTO_REPROVADO, orcamento, campos, agora);
    }

    public static EventoSaida orcamentoExpirado(Orcamento orcamento, LocalDateTime agora) {
        return evento(ORCAMENTO_EXPIRADO, orcamento, camposOrcamento(orcamento), agora);
    }

    public static EventoSaida pagamentoConfirmado(UUID orcamentoUuid, UUID osUuid, UUID pedidoUuid, Dinheiro valor,
                                                  LocalDateTime pagoEm, boolean entregaLiberada) {
        Map<String, Object> campos = new LinkedHashMap<>();
        campos.put("orcamentoUuid", orcamentoUuid.toString());
        campos.put("pedidoUuid", pedidoUuid.toString());
        campos.put("valor", valor.valor());
        campos.put("pagoEm", instanteUtc(pagoEm));
        campos.put("entregaLiberada", entregaLiberada);
        return new EventoSaida(UUID.randomUUID(), PAGAMENTO_CONFIRMADO, osUuid, orcamentoUuid, pagoEm, campos);
    }

    public static EventoSaida pagamentoEstornado(UUID orcamentoUuid, UUID osUuid, UUID pedidoUuid, Dinheiro valor,
                                                 LocalDateTime agora) {
        Map<String, Object> campos = new LinkedHashMap<>();
        campos.put("orcamentoUuid", orcamentoUuid.toString());
        campos.put("pedidoUuid", pedidoUuid.toString());
        campos.put("valor", valor.valor());
        return new EventoSaida(UUID.randomUUID(), PAGAMENTO_ESTORNADO, osUuid, orcamentoUuid, agora, campos);
    }

    public static EventoSaida cobrancaFalhou(UUID orcamentoUuid, UUID osUuid, String motivoFalha, int tentativa,
                                             LocalDateTime agora) {
        Map<String, Object> campos = new LinkedHashMap<>();
        campos.put("orcamentoUuid", orcamentoUuid.toString());
        campos.put("motivoFalha", motivoFalha == null ? "falha na cobrança" : motivoFalha);
        campos.put("tentativa", tentativa);
        return new EventoSaida(UUID.randomUUID(), COBRANCA_FALHOU, osUuid, orcamentoUuid, agora, campos);
    }

    /**
     * Formato de instante do contrato (API_CONTRACTS §6.1): UTC, truncado a segundos, {@code YYYY-MM-DDTHH:mm:ssZ}.
     * Os {@link LocalDateTime} do Billing são sempre UTC (relógio {@code Clock.systemUTC()}).
     */
    public static String instanteUtc(LocalDateTime momento) {
        return FORMATO_INSTANTE.format(momento.truncatedTo(ChronoUnit.SECONDS).atOffset(ZoneOffset.UTC));
    }

    private static EventoSaida evento(String tipo, Orcamento orcamento, Map<String, Object> campos,
                                      LocalDateTime agora) {
        return new EventoSaida(UUID.randomUUID(), tipo, orcamento.getOrdemServicoUuid(), orcamento.getUuid(),
                agora, campos);
    }

    private static Map<String, Object> camposOrcamento(Orcamento orcamento) {
        Map<String, Object> campos = new LinkedHashMap<>();
        campos.put("orcamentoUuid", orcamento.getUuid().toString());
        campos.put("tipo", orcamento.getTipo().name());
        return campos;
    }

    private static List<Map<String, Object>> itens(Orcamento orcamento) {
        List<Map<String, Object>> itens = new ArrayList<>();
        for (ItemOrcamento item : orcamento.getItens()) {
            Map<String, Object> campos = new LinkedHashMap<>();
            if (item.referenciaUuid() != null) {
                campos.put("referenciaUuid", item.referenciaUuid().toString());
            }
            if (item.tipo() != null) {
                campos.put("tipo", item.tipo().name());
            }
            campos.put("descricao", item.descricao());
            campos.put("valorUnitario", item.valorUnitario().valor());
            campos.put("quantidade", item.quantidade().valor());
            itens.add(campos);
        }
        return itens;
    }
}
