package com.fiap.mekano.billing.application.service.pedidopagamento;

import com.fiap.mekano.billing.domain.event.PedidoPagamentoCriadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.MercadoPagoException;
import com.fiap.mekano.billing.domain.gateway.PedidoMercadoPago;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.application.service.pagamento.PagamentoEfeitos;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PedidoPagamentoServiceTest {

    @Mock
    OrcamentoRepositoryPort orcamentoRepository;

    @Mock
    PedidoPagamentoRepositoryPort pedidoRepository;

    @Mock
    MercadoPagoGatewayPort gateway;

    @Mock
    PagamentoEfeitos outboxPort;

    @Mock
    PagamentoRepositoryPort pagamentoRepository;

    @Mock
    Event<PedidoPagamentoCriadoEvent> pedidoCriadoEvent;

    PedidoPagamentoService service;

    @BeforeEach
    void setUp() {
        service = new PedidoPagamentoService(
                orcamentoRepository, pedidoRepository, pagamentoRepository, gateway, outboxPort, pedidoCriadoEvent);
    }

    @Test
    void criaPedidoParaOrcamentoAprovadoPorOrdemServicoEDisparaEvento() {
        UUID ordemServicoUuid = UUID.randomUUID();
        Orcamento orcamento = orcamentoAprovado(ordemServicoUuid);
        when(orcamentoRepository.findByOrdemServicoUuid(ordemServicoUuid)).thenReturn(List.of(orcamento));
        when(orcamentoRepository.findByUuidForUpdate(orcamento.getUuid())).thenReturn(Optional.of(orcamento));
        when(pedidoRepository.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.empty());
        when(pedidoRepository.save(any(PedidoPagamento.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ResultadoCriacaoPedido resultado = service.criar(ordemServicoUuid, null);

        assertTrue(resultado.novo());
        assertEquals(StatusPedidoPagamento.PENDENTE, resultado.pedido().getStatus());
        assertEquals(ordemServicoUuid, resultado.pedido().getOrdemServicoUuid());
        assertEquals(orcamento.getValorTotal(), resultado.pedido().getValor());
        verify(pedidoCriadoEvent).fire(any(PedidoPagamentoCriadoEvent.class));
    }

    @Test
    void replayDePedidoAguardandoPagamentoNaoCriaNemReprocessa() {
        UUID ordemServicoUuid = UUID.randomUUID();
        Orcamento orcamento = orcamentoAprovado(ordemServicoUuid);
        PedidoPagamento existente = PedidoPagamento.criar(
                orcamento.getUuid(), ordemServicoUuid, orcamento.getValorTotal(), orcamento.getDescricao());
        existente.marcarAguardandoPagamento("ORD-1", "QR", "created");
        when(orcamentoRepository.findByUuidForUpdate(orcamento.getUuid())).thenReturn(Optional.of(orcamento));
        when(pedidoRepository.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(existente));

        ResultadoCriacaoPedido resultado = service.criar(ordemServicoUuid, orcamento.getUuid());

        assertFalse(resultado.novo());
        assertEquals(existente.getUuid(), resultado.pedido().getUuid());
        verify(pedidoRepository, never()).save(any());
        verify(pedidoCriadoEvent, never()).fire(any());
    }

    @Test
    void rejeitaOrcamentoNaoAprovadoOrdemServicoDivergenteEMultiplosAprovados() {
        UUID ordemServicoUuid = UUID.randomUUID();
        Orcamento pendente = Orcamento.criar("Pendente", itens(), ordemServicoUuid);
        when(orcamentoRepository.findByUuidForUpdate(pendente.getUuid())).thenReturn(Optional.of(pendente));
        DomainException naoAprovado = assertThrows(DomainException.class,
                () -> service.criar(ordemServicoUuid, pendente.getUuid()));
        assertEquals(409, naoAprovado.getStatus());

        Orcamento aprovado = orcamentoAprovado(ordemServicoUuid);
        when(orcamentoRepository.findByUuidForUpdate(aprovado.getUuid())).thenReturn(Optional.of(aprovado));
        DomainException divergente = assertThrows(DomainException.class,
                () -> service.criar(UUID.randomUUID(), aprovado.getUuid()));
        assertEquals(409, divergente.getStatus());

        when(orcamentoRepository.findByOrdemServicoUuid(ordemServicoUuid))
                .thenReturn(List.of(aprovado, orcamentoAprovado(ordemServicoUuid)));
        DomainException ambiguo = assertThrows(DomainException.class,
                () -> service.criar(ordemServicoUuid, null));
        assertEquals(409, ambiguo.getStatus());
    }

    @Test
    void rejeitaCriacaoSemOrcamentoNemOrdemServico() {
        DomainException exception = assertThrows(DomainException.class,
                () -> service.criar(null, null));

        assertEquals(400, exception.getStatus());
        verifyNoMoreInteractions(orcamentoRepository, pedidoRepository);
    }

    @Test
    void processaPedidoComSucessoEMarcaAguardandoPagamento() {
        PedidoPagamento pedido = pedidoPendente();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.criarPedidoQr(any())).thenReturn(
                new PedidoMercadoPago("ORD-1", "created", "created", "QR-DATA"));
        when(pedidoRepository.save(any(PedidoPagamento.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PedidoPagamento processado = service.processar(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.AGUARDANDO_PAGAMENTO, processado.getStatus());
        assertEquals("ORD-1", processado.getMercadoPagoOrderId());
        assertEquals("QR-DATA", processado.getQrData());
    }

    @Test
    void falhaDoGatewayMantemPedidoRetentavel() {
        PedidoPagamento pedido = pedidoPendente();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.criarPedidoQr(any())).thenThrow(new MercadoPagoException("timeout"));
        when(pedidoRepository.save(any(PedidoPagamento.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PedidoPagamento processado = service.processar(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.FALHA, processado.getStatus());
        assertEquals("timeout", processado.getErroMensagem());
        assertTrue(processado.podeTentarNovamente());
    }

    @Test
    void sincronizacaoProcessadaConfirmaERegistraEventoComOrdemDeServico() {
        UUID ordemServicoUuid = UUID.randomUUID();
        PedidoPagamento pedido = PedidoPagamento.criar(
                UUID.randomUUID(), ordemServicoUuid, Dinheiro.de(new BigDecimal("100.00")), "Serviço");
        pedido.marcarAguardandoPagamento("ORD-1", "QR", "created");
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));
        when(gateway.consultarPedido("ORD-1")).thenReturn(
                new PedidoMercadoPago("ORD-1", "processed", "accredited", "QR"));
        when(pedidoRepository.save(any(PedidoPagamento.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PedidoPagamento sincronizado = service.sincronizar(pedido.getUuid());

        assertEquals(StatusPedidoPagamento.PAGO, sincronizado.getStatus());
        verify(outboxPort).confirmado(eq(pedido.getOrcamentoUuid()), eq(ordemServicoUuid), eq(pedido.getUuid()),
                eq(pedido.getValor()), any());
    }

    @Test
    void sincronizacaoSemIdentificadorDoGatewayRetorna409() {
        PedidoPagamento pedido = pedidoPendente();
        when(pedidoRepository.findByUuidForUpdate(pedido.getUuid())).thenReturn(Optional.of(pedido));

        DomainException exception = assertThrows(DomainException.class,
                () -> service.sincronizar(pedido.getUuid()));

        assertEquals(409, exception.getStatus());
        verifyNoMoreInteractions(gateway);
    }

    @Test
    void simulacaoNegadaQuandoGatewayNaoPermite() {
        when(gateway.permiteSimulacao()).thenReturn(false);

        DomainException exception = assertThrows(DomainException.class,
                () -> service.simularPagamento(UUID.randomUUID()));

        assertEquals(403, exception.getStatus());
        verify(pedidoRepository, never()).findByUuidForUpdate(any());
    }

    private PedidoPagamento pedidoPendente() {
        return PedidoPagamento.criar(
                UUID.randomUUID(), UUID.randomUUID(), Dinheiro.de(new BigDecimal("100.00")), "Serviço");
    }

    private Orcamento orcamentoAprovado(UUID ordemServicoUuid) {
        Orcamento orcamento = Orcamento.criar("Serviço", itens(), ordemServicoUuid);
        orcamento.aprovar();
        return orcamento;
    }

    private List<ItemOrcamento> itens() {
        return List.of(new ItemOrcamento(
                "Mão de obra",
                new Quantidade(1),
                new Dinheiro(new BigDecimal("100.00"))));
    }
}
