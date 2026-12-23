package com.fiap.mekano.billing.application.service.evento;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiap.mekano.billing.application.service.orcamento.OrcamentoNotificador;
import com.fiap.mekano.billing.application.service.orcamento.RefazerOrcamentoService;
import com.fiap.mekano.billing.application.service.pagamento.CancelamentoPagamentosService;
import com.fiap.mekano.billing.application.service.pedidopagamento.PedidoPagamentoService;
import com.fiap.mekano.billing.application.service.pedidopagamento.ResultadoCriacaoPedido;
import com.fiap.mekano.billing.domain.event.EventoSaida;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.TipoItem;
import com.fiap.mekano.billing.domain.model.TipoOrcamento;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.ProcessedEventPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TratadorEventosOsTest {

    static final Instant AGORA = Instant.parse("2026-12-20T12:00:00Z");
    static final LocalDateTime AGORA_LOCAL = LocalDateTime.ofInstant(AGORA, ZoneOffset.UTC);

    @Mock
    ProcessedEventPort processed;

    @Mock
    OrcamentoRepositoryPort orcamentos;

    @Mock
    PedidoPagamentoRepositoryPort pedidos;

    @Mock
    OrcamentoNotificador notificador;

    @Mock
    PedidoPagamentoService pedidoService;

    @Mock
    CancelamentoPagamentosService cancelamento;

    @Mock
    RefazerOrcamentoService refazer;

    @Mock
    EventoSaidaPort outbox;

    TratadorEventosOs tratador;
    ObjectMapper mapper = new ObjectMapper();
    UUID eventId = UUID.randomUUID();
    UUID os = UUID.randomUUID();
    UUID cliente = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        tratador = new TratadorEventosOs(processed, orcamentos, pedidos, notificador, pedidoService, cancelamento,
                refazer, outbox, Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    @Test
    void diagnosticoGeraOrcamentoInicialComPrazoEPublica() throws Exception {
        when(processed.registrarSeNovo(eventId, "DiagnosticoFinalizado")).thenReturn(true);
        when(orcamentos.findVigenteInicialPorOrdemServico(os)).thenReturn(Optional.empty());
        when(orcamentos.save(any(Orcamento.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UUID peca = UUID.randomUUID();

        tratador.diagnosticoFinalizado(eventId, os, corpo("""
                {"clienteUuid":"%s","descricao":" Revisão completa ","itens":[
                 {"descricao":"Pastilha","quantidade":2,"valorUnitario":"30.00","tipo":"PECA","referenciaUuid":"%s"},
                 {"descricao":"Mão de obra","quantidade":1,"valorUnitario":"100.00"}]}
                """.formatted(cliente, peca)));

        ArgumentCaptor<Orcamento> salvo = ArgumentCaptor.forClass(Orcamento.class);
        verify(orcamentos).save(salvo.capture());
        assertEquals(new BigDecimal("160.00"), salvo.getValue().getValorTotal().valor());
        assertEquals(AGORA_LOCAL.plusHours(72), salvo.getValue().getExpiraEm());
        assertEquals(cliente, salvo.getValue().getClienteUuid());
        assertEquals("Revisão completa", salvo.getValue().getDescricao());
        verify(notificador).gerado(salvo.getValue(), null);
    }

    @Test
    void diagnosticoReentregueNaoDuplica() throws Exception {
        when(processed.registrarSeNovo(eventId, "DiagnosticoFinalizado")).thenReturn(false);

        tratador.diagnosticoFinalizado(eventId, os, corpo("{}"));

        verifyNoInteractions(orcamentos, notificador);
    }

    @Test
    void diagnosticoRecusaOsComOrcamentoVigenteEPayloadInvalido() throws Exception {
        when(processed.registrarSeNovo(any(), any())).thenReturn(true);
        when(orcamentos.findVigenteInicialPorOrdemServico(os))
                .thenReturn(Optional.of(Orcamento.criar("Vigente", itens(), os)));
        String valido = """
                {"clienteUuid":"%s","descricao":"X","itens":[{"descricao":"A","quantidade":1,"valorUnitario":"1.00"}]}
                """.formatted(cliente);
        assertEquals(409, assertThrows(DomainException.class,
                () -> tratador.diagnosticoFinalizado(eventId, os, corpo(valido))).getStatus());

        assertThrows(MensagemInvalidaException.class, () -> tratador.diagnosticoFinalizado(eventId, os,
                corpo("{\"descricao\":\"X\",\"itens\":[]}")));
        assertThrows(MensagemInvalidaException.class, () -> tratador.diagnosticoFinalizado(eventId, os,
                corpo("{\"clienteUuid\":\"" + cliente + "\",\"descricao\":\"X\",\"itens\":[]}")));
        assertThrows(MensagemInvalidaException.class, () -> tratador.diagnosticoFinalizado(eventId, os,
                corpo("{\"clienteUuid\":\"" + cliente + "\",\"descricao\":\" \",\"itens\":[{\"descricao\":\"A\","
                        + "\"quantidade\":1,\"valorUnitario\":\"1\"}]}")));
        assertThrows(MensagemInvalidaException.class, () -> tratador.diagnosticoFinalizado(eventId, os,
                corpo("{\"clienteUuid\":\"" + cliente + "\",\"descricao\":\"X\",\"itens\":[{\"descricao\":\"A\","
                        + "\"quantidade\":1,\"valorUnitario\":\"abc\"}]}")));
        verify(orcamentos, never()).save(any());
    }

    @Test
    void osFinalizadaCriaPedidoParaOriginalEAdendosAprovadosNaoPagos() throws Exception {
        when(processed.registrarSeNovo(eventId, "OSFinalizada")).thenReturn(true);
        Orcamento inicial = Orcamento.criarInicial("Inicial", itens(), os, cliente, AGORA_LOCAL);
        inicial.aprovar();
        Orcamento adendo = Orcamento.emitirAdendo(inicial, "Adendo", itens(), AGORA_LOCAL);
        adendo.aprovar();
        Orcamento adendoPendente = Orcamento.emitirAdendo(inicial, "Pendente", itens(), AGORA_LOCAL);
        when(orcamentos.findByOrdemServicoUuid(os)).thenReturn(List.of(inicial, adendo, adendoPendente));
        when(pedidos.findByOrcamentoUuid(any())).thenReturn(Optional.empty());
        PedidoPagamento p1 = PedidoPagamento.criar(inicial.getUuid(), os, inicial.getValorTotal(), "x");
        PedidoPagamento p2 = PedidoPagamento.criar(adendo.getUuid(), os, adendo.getValorTotal(), "y");
        when(pedidoService.criar(os, inicial.getUuid()))
                .thenReturn(new ResultadoCriacaoPedido(p1, true));
        when(pedidoService.criar(os, adendo.getUuid()))
                .thenReturn(new ResultadoCriacaoPedido(p2, true));

        List<UUID> criados = tratador.osFinalizada(eventId, os, corpo("{}"));

        assertEquals(List.of(p1.getUuid(), p2.getUuid()), criados);
        verify(outbox, never()).registrar(any());
    }

    @Test
    void osFinalizadaSemOrcamentoAprovadoPublicaCobrancaFalhou() throws Exception {
        when(processed.registrarSeNovo(eventId, "OSFinalizada")).thenReturn(true);
        when(orcamentos.findByOrdemServicoUuid(os)).thenReturn(List.of());

        assertTrue(tratador.osFinalizada(eventId, os, corpo("{}")).isEmpty());

        ArgumentCaptor<EventoSaida> evento = ArgumentCaptor.forClass(EventoSaida.class);
        verify(outbox).registrar(evento.capture());
        assertEquals("CobrancaFalhou", evento.getValue().eventType());
        assertEquals(os, evento.getValue().osUuid());
        verifyNoInteractions(pedidoService);
    }

    @Test
    void osFinalizadaReentregueNaoCobraDeNovo() throws Exception {
        when(processed.registrarSeNovo(eventId, "OSFinalizada")).thenReturn(false);

        assertTrue(tratador.osFinalizada(eventId, os, corpo("{}")).isEmpty());
        verifyNoInteractions(orcamentos, pedidoService, outbox);
    }

    @Test
    void osCanceladaCancelaEEstornaUmaVez() {
        when(processed.registrarSeNovo(eventId, "OSCancelada")).thenReturn(true, false);

        tratador.osCancelada(eventId, os);
        tratador.osCancelada(eventId, os);

        verify(cancelamento).cancelarOuEstornarDaOrdemServico(os);
        verifyNoInteractions(refazer);
    }

    @Test
    void refazerOrcamentoDelegaComOTipo() throws Exception {
        when(processed.registrarSeNovo(eventId, "RefazerOrcamentoSolicitado")).thenReturn(true);
        UUID orcamento = UUID.randomUUID();

        tratador.refazerOrcamento(eventId, os, corpo("{\"orcamentoUuid\":\"" + orcamento + "\",\"tipo\":\"ADENDO\"}"));

        verify(refazer).refazer(eventId, os, orcamento, TipoOrcamento.ADENDO);
    }

    @Test
    void refazerOrcamentoComTipoInvalidoEMensagemInvalida() throws Exception {
        when(processed.registrarSeNovo(eventId, "RefazerOrcamentoSolicitado")).thenReturn(true);

        assertThrows(MensagemInvalidaException.class, () -> tratador.refazerOrcamento(eventId, os,
                corpo("{\"orcamentoUuid\":\"" + UUID.randomUUID() + "\",\"tipo\":\"OUTRO\"}")));
        verifyNoInteractions(refazer);
    }

    private JsonNode corpo(String json) throws Exception {
        return mapper.readTree(json);
    }

    private List<ItemOrcamento> itens() {
        return List.of(new ItemOrcamento("Serviço", new Quantidade(1), Dinheiro.de(new BigDecimal("50.00")),
                TipoItem.SERVICO, null));
    }
}
