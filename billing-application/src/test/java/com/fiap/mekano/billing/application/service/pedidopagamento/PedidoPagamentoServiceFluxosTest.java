package com.fiap.mekano.billing.application.service.pedidopagamento;

import com.fiap.mekano.billing.application.service.pagamento.PagamentoEfeitos;
import com.fiap.mekano.billing.domain.event.PedidoPagamentoCriadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.gateway.PedidoMercadoPago;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import jakarta.enterprise.event.Event;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Fluxos do ciclo de vida do pedido Mercado Pago: retentativa, sincronização, cancelamento e simulação. */
@ExtendWith(MockitoExtension.class)
class PedidoPagamentoServiceFluxosTest {

    @Mock
    OrcamentoRepositoryPort orcamentoRepository;

    @Mock
    PedidoPagamentoRepositoryPort pedidoRepository;

    @Mock
    PagamentoRepositoryPort pagamentoRepository;

    @Mock
    MercadoPagoGatewayPort gateway;

    @Mock
    PagamentoEfeitos efeitos;

    @Mock
    Event<PedidoPagamentoCriadoEvent> pedidoCriadoEvent;

    PedidoPagamentoService service;

    @BeforeEach
    void setUp() {
        service = new PedidoPagamentoService(
                orcamentoRepository, pedidoRepository, pagamentoRepository, gateway, efeitos, pedidoCriadoEvent);
        service.self = service;
    }

    // ---- criação, replay e processamento após o commit ----

    @Test
    void replayDePedidoRetentavelRedisparaOProcessamento() {
        Orcamento orcamento = orcamentoAprovado(UUID.randomUUID());
        PedidoPagamento existente = pedidoPendente();
        when(orcamentoRepository.findByUuidForUpdate(orcamento.getUuid())).thenReturn(Optional.of(orcamento));
        when(pedidoRepository.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(existente));

        ResultadoCriacaoPedido resultado = service.criar(null, orcamento.getUuid());

        assertFalse(resultado.novo());
        verify(pedidoCriadoEvent).fire(any(PedidoPagamentoCriadoEvent.class));
    }

    @Test
    void pedidoCanceladoPermiteUmNovoPedido() {
        Orcamento orcamento = orcamentoAprovado(UUID.randomUUID());
        PedidoPagamento cancelado = pedidoPendente();
        cancelado.marcarCancelado();
        when(orcamentoRepository.findByUuidForUpdate(orcamento.getUuid())).thenReturn(Optional.of(orcamento));
        when(pedidoRepository.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(cancelado));
        when(pagamentoRepository.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.empty());
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));

        ResultadoCriacaoPedido resultado = service.criar(null, orcamento.getUuid());

        assertTrue(resultado.novo());
        verify(pedidoCriadoEvent).fire(any(PedidoPagamentoCriadoEvent.class));
    }

    @Test
    void pagamentoManualConfirmadoImpedeNovoPedido() {
        Orcamento orcamento = orcamentoAprovado(UUID.randomUUID());
        Pagamento confirmado = Pagamento.criar(orcamento.getUuid(), orcamento.getValorTotal());
        confirmado.confirmar("REF-1");
        when(orcamentoRepository.findByUuidForUpdate(orcamento.getUuid())).thenReturn(Optional.of(orcamento));
        when(pedidoRepository.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.empty());
        when(pagamentoRepository.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(confirmado));

        DomainException exception = assertThrows(DomainException.class,
                () -> service.criar(null, orcamento.getUuid()));

        assertEquals(409, exception.getStatus());
        verify(pedidoRepository, never()).save(any());
    }

    @Test
    void aoCriarPedidoProcessaOPedidoEEngoleFalhasInesperadas() {
        PedidoPagamento pedido = pedidoPendente();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.criarPedidoQr(any())).thenReturn(new PedidoMercadoPago("ORD-1", "created", "created", "QR"));
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));

        service.aoCriarPedido(new PedidoPagamentoCriadoEvent(pedido.getUuid()));

        assertEquals(StatusPedidoPagamento.AGUARDANDO_PAGAMENTO, pedido.getStatus());

        UUID inexistente = UUID.randomUUID();
        when(pedidoRepository.findByUuidForUpdate(inexistente)).thenReturn(Optional.empty());
        assertDoesNotThrow(() -> service.aoCriarPedido(new PedidoPagamentoCriadoEvent(inexistente)));
    }

    @Test
    void processarIgnoraPedidoForaDeEstadoProcessavel() {
        PedidoPagamento pedido = aguardando();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));

        PedidoPagamento resultado = service.processar(pedido.getUuid());

        assertSame(pedido, resultado);
        verifyNoInteractions(gateway);
        verify(pedidoRepository, never()).save(any());
    }

    // ---- nova tentativa ----

    @Test
    void tentarNovamenteRecusaPedidoQueNaoEhRetentavel() {
        PedidoPagamento pedido = aguardando();
        when(pedidoRepository.findByUuid(pedido.getUuid())).thenReturn(Optional.of(pedido));

        DomainException exception = assertThrows(DomainException.class,
                () -> service.tentarNovamente(pedido.getUuid()));

        assertEquals(409, exception.getStatus());
    }

    @Test
    void tentarNovamenteReprocessaPedidoEmFalha() {
        PedidoPagamento pedido = pedidoPendente();
        pedido.marcarFalha("timeout");
        when(pedidoRepository.findByUuid(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.criarPedidoQr(any())).thenReturn(new PedidoMercadoPago("ORD-2", "created", "created", "QR"));
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));

        PedidoPagamento resultado = service.tentarNovamente(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.AGUARDANDO_PAGAMENTO, resultado.getStatus());
        assertEquals("ORD-2", resultado.getMercadoPagoOrderId());
    }

    // ---- sincronização ----

    @Test
    void sincronizacaoDePedidoCanceladoNaoConsultaOGateway() {
        PedidoPagamento pedido = aguardando();
        pedido.marcarCancelado();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));

        PedidoPagamento resultado = service.sincronizar(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.CANCELADO, resultado.getStatus());
        verifyNoInteractions(gateway);
    }

    @Test
    void sincronizacaoDePedidoPagoRegistraEstornoInformadoPeloGatewayUmaUnicaVez() {
        PedidoPagamento pedido = aguardando();
        pedido.confirmarPagamento("accredited");
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.consultarPedido("ORD-1")).thenReturn(new PedidoMercadoPago("ORD-1", "refunded", "refunded", "QR"));
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));

        PedidoPagamento resultado = service.sincronizar(pedido.getUuid());
        // reenvio do mesmo webhook: pedido já ESTORNADO é finalizado e não consulta nem emite de novo
        PedidoPagamento reenvio = service.sincronizar(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.ESTORNADO, resultado.getStatus());
        assertEquals(StatusPedidoPagamento.ESTORNADO, reenvio.getStatus());
        verify(efeitos, times(1)).estornado(pedido.getOrcamentoUuid(), pedido.getOrdemServicoUuid(),
                pedido.getUuid(), pedido.getValor());
        verify(gateway, times(1)).consultarPedido("ORD-1");
    }

    @Test
    void sincronizacaoDePedidoPagoComGatewayProcessedEhIdempotente() {
        PedidoPagamento pedido = aguardando();
        pedido.confirmarPagamento("accredited");
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.consultarPedido("ORD-1")).thenReturn(new PedidoMercadoPago("ORD-1", "processed", "ok", "QR"));

        PedidoPagamento resultado = service.sincronizar(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.PAGO, resultado.getStatus());
        verifyNoInteractions(efeitos);
    }

    @Test
    void estornoInformadoParaPedidoNaoPagoEhIgnoradoSemErro() {
        PedidoPagamento aguardando = aguardando();
        when(pedidoRepository.findByUuidForUpdate(aguardando.getUuid())).thenReturn(Optional.of(aguardando));
        when(gateway.consultarPedido("ORD-1")).thenReturn(new PedidoMercadoPago("ORD-1", "refunded", "refunded", "QR"));

        PedidoPagamento pedido = service.sincronizar(aguardando.getUuid());

        assertEquals(StatusPedidoPagamento.AGUARDANDO_PAGAMENTO, pedido.getStatus());
        verifyNoInteractions(efeitos);
        verify(pedidoRepository, never()).save(any());
    }

    @Test
    void sincronizacaoCanceladaNoGatewayCancelaOPedido() {
        PedidoPagamento pedido = sincronizadoCom("canceled");

        assertEquals(StatusPedidoPagamento.CANCELADO, pedido.getStatus());
        verifyNoInteractions(efeitos);
    }

    @Test
    void sincronizacaoRecusadaCancelaEAvisaARecepcao() {
        PedidoPagamento pedido = sincronizadoCom("rejected");

        assertEquals(StatusPedidoPagamento.CANCELADO, pedido.getStatus());
        verify(efeitos).recusadoOuExpirado(pedido.getUuid(), pedido.getOrdemServicoUuid(), "RECUSADO");
    }

    @Test
    void sincronizacaoExpiradaExpiraEAvisaARecepcao() {
        PedidoPagamento pedido = sincronizadoCom("expired");

        assertEquals(StatusPedidoPagamento.EXPIRADO, pedido.getStatus());
        verify(efeitos).recusadoOuExpirado(pedido.getUuid(), pedido.getOrdemServicoUuid(), "EXPIRADO");
    }

    @Test
    void sincronizacaoDeStatusDesconhecidoMantemAguardandoPagamento() {
        PedidoPagamento pedido = sincronizadoCom("created");

        assertEquals(StatusPedidoPagamento.AGUARDANDO_PAGAMENTO, pedido.getStatus());
        verifyNoInteractions(efeitos);
    }

    @Test
    void sincronizacaoSemStatusNoGatewayTrataComoDesconhecido() {
        PedidoPagamento pedido = aguardando();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.consultarPedido("ORD-1")).thenReturn(new PedidoMercadoPago("ORD-1", null, null, "QR"));
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));

        assertEquals(StatusPedidoPagamento.AGUARDANDO_PAGAMENTO, service.sincronizar(pedido.getUuid()).getStatus());
    }

    @Test
    void sincronizacaoComPagamentoManualJaConfirmadoEstornaOExcedente() {
        PedidoPagamento pedido = aguardando();
        Pagamento manual = Pagamento.criar(pedido.getOrcamentoUuid(), pedido.getValor());
        manual.confirmar("REF-MANUAL");
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.consultarPedido("ORD-1")).thenReturn(new PedidoMercadoPago("ORD-1", "processed", "ok", "QR"));
        when(pagamentoRepository.findByOrcamentoUuid(pedido.getOrcamentoUuid())).thenReturn(Optional.of(manual));
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));

        PedidoPagamento resultado = service.sincronizar(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.ESTORNADO, resultado.getStatus());
        verify(gateway).estornarPedido("ORD-1");
        verify(efeitos, never()).confirmado(any(), any(), any(), any(), any());
    }

    // ---- cancelamento ----

    @Test
    void cancelarPedidoJaCanceladoEhIdempotente() {
        PedidoPagamento pedido = pedidoPendente();
        pedido.marcarCancelado();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));

        assertSame(pedido, service.cancelar(pedido.getUuid()));
        verify(pedidoRepository, never()).save(any());
    }

    @Test
    void cancelarPedidoFinalizadoRetorna409() {
        PedidoPagamento pedido = aguardando();
        pedido.confirmarPagamento("accredited");
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));

        DomainException exception = assertThrows(DomainException.class, () -> service.cancelar(pedido.getUuid()));

        assertEquals(409, exception.getStatus());
    }

    @Test
    void cancelarPedidoAguardandoPagamentoCancelaNoGateway() {
        PedidoPagamento pedido = aguardando();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));

        PedidoPagamento resultado = service.cancelar(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.CANCELADO, resultado.getStatus());
        verify(gateway).cancelarPedido("ORD-1");
    }

    @Test
    void cancelarPedidoSemOrderNoGatewayNaoChamaOMercadoPago() {
        PedidoPagamento pedido = pedidoPendente();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));

        assertEquals(StatusPedidoPagamento.CANCELADO, service.cancelar(pedido.getUuid()).getStatus());
        verifyNoInteractions(gateway);
    }

    // ---- simulação ----

    @Test
    void simularPedidoJaPagoRetornaSemAlterar() {
        PedidoPagamento pedido = aguardando();
        pedido.confirmarPagamento("accredited");
        when(gateway.permiteSimulacao()).thenReturn(true);
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));

        assertSame(pedido, service.simularPagamento(pedido.getUuid()));
        verify(pedidoRepository, never()).save(any());
    }

    @Test
    void simularPedidoCanceladoRetorna409() {
        PedidoPagamento pedido = pedidoPendente();
        pedido.marcarCancelado();
        when(gateway.permiteSimulacao()).thenReturn(true);
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));

        DomainException exception = assertThrows(DomainException.class,
                () -> service.simularPagamento(pedido.getUuid()));

        assertEquals(409, exception.getStatus());
    }

    @Test
    void simularPedidoPendenteGeraOrderSimuladaEConfirma() {
        PedidoPagamento pedido = pedidoPendente();
        when(gateway.permiteSimulacao()).thenReturn(true);
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(pagamentoRepository.findByOrcamentoUuid(pedido.getOrcamentoUuid())).thenReturn(Optional.empty());
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));

        PedidoPagamento resultado = service.simularPagamento(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.PAGO, resultado.getStatus());
        assertTrue(resultado.getMercadoPagoOrderId().startsWith("SIMULADO-"));
        verify(efeitos).confirmado(eq(pedido.getOrcamentoUuid()), eq(pedido.getOrdemServicoUuid()),
                eq(pedido.getUuid()), eq(pedido.getValor()), any());
    }

    // ---- consultas e validações de entrada ----

    @Test
    void buscarPedidoInexistenteRetorna404() {
        UUID uuid = UUID.randomUUID();
        when(pedidoRepository.findByUuid(uuid)).thenReturn(Optional.empty());

        assertEquals(404, assertThrows(DomainException.class, () -> service.buscar(uuid)).getStatus());
    }

    @Test
    void listarPorOrdemServicoExigeOIdentificador() {
        assertEquals(400, assertThrows(DomainException.class,
                () -> service.listarPorOrdemServico(null)).getStatus());

        UUID os = UUID.randomUUID();
        PedidoPagamento pedido = pedidoPendente();
        when(pedidoRepository.findByOrdemServicoUuid(os)).thenReturn(List.of(pedido));

        assertEquals(List.of(pedido), service.listarPorOrdemServico(os));
    }

    @Test
    void criarComOrcamentoInexistenteOuSemAprovadosRetorna404() {
        UUID orcamentoUuid = UUID.randomUUID();
        when(orcamentoRepository.findByUuidForUpdate(orcamentoUuid)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(DomainException.class,
                () -> service.criar(null, orcamentoUuid)).getStatus());

        UUID os = UUID.randomUUID();
        when(orcamentoRepository.findByOrdemServicoUuid(os)).thenReturn(List.of());
        assertEquals(404, assertThrows(DomainException.class, () -> service.criar(os, null)).getStatus());
    }

    @Test
    void criarParaOrcamentoSemOrdemDeServicoRetorna409() {
        Orcamento semOs = orcamentoAprovado(null);
        when(orcamentoRepository.findByUuidForUpdate(semOs.getUuid())).thenReturn(Optional.of(semOs));

        assertEquals(409, assertThrows(DomainException.class,
                () -> service.criar(null, semOs.getUuid())).getStatus());
    }

    // ---- apoio ----

    private PedidoPagamento sincronizadoCom(String statusGateway) {
        PedidoPagamento pedido = aguardando();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.consultarPedido("ORD-1"))
                .thenReturn(new PedidoMercadoPago("ORD-1", statusGateway, "detalhe", "QR"));
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(i -> i.getArgument(0));
        return service.sincronizar(pedido.getUuid());
    }

    private PedidoPagamento pedidoPendente() {
        return PedidoPagamento.criar(
                UUID.randomUUID(), UUID.randomUUID(), Dinheiro.de(new BigDecimal("100.00")), "Serviço");
    }

    private PedidoPagamento aguardando() {
        PedidoPagamento pedido = pedidoPendente();
        pedido.marcarAguardandoPagamento("ORD-1", "QR", "created");
        return pedido;
    }

    private Orcamento orcamentoAprovado(UUID ordemServicoUuid) {
        Orcamento orcamento = Orcamento.criar("Serviço", List.of(new ItemOrcamento(
                "Mão de obra", new Quantidade(1), new Dinheiro(new BigDecimal("100.00")))), ordemServicoUuid);
        orcamento.aprovar();
        return orcamento;
    }
}
