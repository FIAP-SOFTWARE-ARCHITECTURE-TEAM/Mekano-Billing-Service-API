package com.fiap.mekano.billing.application.service.evento;

import com.fasterxml.jackson.databind.JsonNode;
import com.fiap.mekano.billing.application.service.orcamento.OrcamentoNotificador;
import com.fiap.mekano.billing.application.service.orcamento.RefazerOrcamentoService;
import com.fiap.mekano.billing.application.service.pagamento.CancelamentoPagamentosService;
import com.fiap.mekano.billing.application.service.pedidopagamento.PedidoPagamentoService;
import com.fiap.mekano.billing.domain.event.EventosBilling;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.model.TipoItem;
import com.fiap.mekano.billing.domain.model.TipoOrcamento;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.ProcessedEventPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Tratamento transacional de cada evento da OS. O registro em {@code processed_events} acontece na mesma
 * transação da mudança de negócio (RN-029): reentrega do mesmo eventId não duplica efeito.
 */
@ApplicationScoped
public class TratadorEventosOs {

    private static final int TAMANHO_MAXIMO_DESCRICAO = 255;

    private final ProcessedEventPort processedEvents;
    private final OrcamentoRepositoryPort orcamentoRepository;
    private final PedidoPagamentoRepositoryPort pedidoRepository;
    private final OrcamentoNotificador notificador;
    private final PedidoPagamentoService pedidoPagamentoService;
    private final CancelamentoPagamentosService cancelamentoPagamentos;
    private final RefazerOrcamentoService refazerOrcamentoService;
    private final EventoSaidaPort outbox;
    private final Clock clock;

    @Inject
    public TratadorEventosOs(ProcessedEventPort processedEvents, OrcamentoRepositoryPort orcamentoRepository,
                             PedidoPagamentoRepositoryPort pedidoRepository, OrcamentoNotificador notificador,
                             PedidoPagamentoService pedidoPagamentoService,
                             CancelamentoPagamentosService cancelamentoPagamentos,
                             RefazerOrcamentoService refazerOrcamentoService, EventoSaidaPort outbox,
                             Clock clock) {
        this.processedEvents = processedEvents;
        this.orcamentoRepository = orcamentoRepository;
        this.pedidoRepository = pedidoRepository;
        this.notificador = notificador;
        this.pedidoPagamentoService = pedidoPagamentoService;
        this.cancelamentoPagamentos = cancelamentoPagamentos;
        this.refazerOrcamentoService = refazerOrcamentoService;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** RN-016: gera o orçamento inicial a partir do diagnóstico e publica {@code OrcamentoGerado}. */
    @Transactional
    public void diagnosticoFinalizado(UUID eventId, UUID osUuid, JsonNode corpo) {
        if (!processedEvents.registrarSeNovo(eventId, ProcessadorEventosOs.DIAGNOSTICO_FINALIZADO)) {
            Log.infof("Evento já processado: eventId=%s", eventId);
            return;
        }
        UUID clienteUuid = ProcessadorEventosOs.uuidObrigatorio(corpo, "clienteUuid");
        List<ItemOrcamento> itens = lerItens(corpo.path("itens"));
        String descricao = corpo.path("descricao").asText("").strip();
        if (descricao.isBlank()) {
            throw new MensagemInvalidaException("descricao ausente");
        }
        if (descricao.length() > TAMANHO_MAXIMO_DESCRICAO) {
            descricao = descricao.substring(0, TAMANHO_MAXIMO_DESCRICAO);
        }
        // RN-018: novo orçamento inicial só depois de reprovação, expiração ou cancelamento (ERR-055).
        if (orcamentoRepository.findVigenteInicialPorOrdemServico(osUuid).isPresent()) {
            throw new DomainException(409, "a OS já possui orçamento vigente: " + osUuid);
        }
        Orcamento orcamento = Orcamento.criarInicial(descricao, itens, osUuid, clienteUuid,
                LocalDateTime.now(clock));
        Orcamento salvo = orcamentoRepository.save(orcamento);
        notificador.gerado(salvo, null);
        Log.infof("Orçamento gerado do diagnóstico: orcamentoUuid=%s, osUuid=%s", salvo.getUuid(), osUuid);
    }

    /**
     * RN-022: cobrança automática do orçamento aprovado e de cada adendo aprovado ainda sem pagamento.
     *
     * @return pedidos criados, para a verificação de falha do gateway depois do commit (RN-014)
     */
    @Transactional
    public List<UUID> osFinalizada(UUID eventId, UUID osUuid, JsonNode corpo) {
        if (!processedEvents.registrarSeNovo(eventId, ProcessadorEventosOs.OS_FINALIZADA)) {
            Log.infof("Evento já processado: eventId=%s", eventId);
            return List.of();
        }
        List<Orcamento> aprovados = orcamentoRepository.findByOrdemServicoUuid(osUuid).stream()
                .filter(orcamento -> orcamento.getStatus() == StatusOrcamento.APROVADO)
                .toList();
        if (aprovados.stream().noneMatch(o -> o.getTipo() == TipoOrcamento.INICIAL)) {
            UUID orcamentoUuid = corpo.hasNonNull("orcamentoUuid")
                    ? ProcessadorEventosOs.uuidObrigatorio(corpo, "orcamentoUuid") : osUuid;
            Log.warnf("Cobrança automática impossível: OS sem orçamento aprovado. osUuid=%s", osUuid);
            outbox.registrar(EventosBilling.cobrancaFalhou(orcamentoUuid, osUuid,
                    "OS sem orçamento aprovado para cobrar", 1, LocalDateTime.now(clock)));
            return List.of();
        }
        List<UUID> pedidos = new ArrayList<>();
        for (Orcamento orcamento : aprovados) {
            boolean jaPago = pedidoRepository.findByOrcamentoUuid(orcamento.getUuid())
                    .map(pedido -> pedido.getStatus() == StatusPedidoPagamento.PAGO).orElse(false);
            if (!jaPago) {
                pedidos.add(pedidoPagamentoService.criar(osUuid, orcamento.getUuid()).pedido().getUuid());
            }
        }
        return pedidos;
    }

    /** RN-004: cancela os pedidos pendentes e estorna o pagamento feito. */
    @Transactional
    public void osCancelada(UUID eventId, UUID osUuid) {
        if (!processedEvents.registrarSeNovo(eventId, ProcessadorEventosOs.OS_CANCELADA)) {
            Log.infof("Evento já processado: eventId=%s", eventId);
            return;
        }
        cancelamentoPagamentos.cancelarOuEstornarDaOrdemServico(osUuid);
    }

    /** RN-043: cancela e refaz o orçamento inicial, ou devolve o adendo a pendente. */
    @Transactional
    public void refazerOrcamento(UUID eventId, UUID osUuid, JsonNode corpo) {
        if (!processedEvents.registrarSeNovo(eventId, ProcessadorEventosOs.REFAZER_ORCAMENTO)) {
            Log.infof("Evento já processado: eventId=%s", eventId);
            return;
        }
        UUID orcamentoUuid = ProcessadorEventosOs.uuidObrigatorio(corpo, "orcamentoUuid");
        TipoOrcamento tipo = lerTipoOrcamento(corpo.path("tipo").asText(""));
        refazerOrcamentoService.refazer(eventId, osUuid, orcamentoUuid, tipo);
    }

    private static TipoOrcamento lerTipoOrcamento(String valor) {
        try {
            return TipoOrcamento.valueOf(valor);
        } catch (IllegalArgumentException exception) {
            throw new MensagemInvalidaException("tipo do orçamento inválido: " + valor, exception);
        }
    }

    private static List<ItemOrcamento> lerItens(JsonNode itens) {
        if (!itens.isArray() || itens.isEmpty()) {
            throw new MensagemInvalidaException("itens ausentes");
        }
        List<ItemOrcamento> resultado = new ArrayList<>();
        for (JsonNode item : itens) {
            try {
                UUID referencia = item.hasNonNull("referenciaUuid")
                        ? UUID.fromString(item.get("referenciaUuid").asText()) : null;
                TipoItem tipo = item.hasNonNull("tipo") ? TipoItem.valueOf(item.get("tipo").asText()) : null;
                resultado.add(new ItemOrcamento(
                        item.path("descricao").asText(""),
                        new Quantidade(item.path("quantidade").asLong(0)),
                        new Dinheiro(new BigDecimal(item.path("valorUnitario").asText("x"))),
                        tipo, referencia));
            } catch (IllegalArgumentException | ArithmeticException exception) {
                throw new MensagemInvalidaException("item do diagnóstico inválido", exception);
            }
        }
        return resultado;
    }
}
