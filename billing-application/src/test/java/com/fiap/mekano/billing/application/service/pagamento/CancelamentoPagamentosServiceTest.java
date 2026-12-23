package com.fiap.mekano.billing.application.service.pagamento;

import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CancelamentoPagamentosServiceTest {

    @Mock
    OrcamentoRepositoryPort orcamentos;

    @Mock
    PedidoPagamentoRepositoryPort pedidos;

    @Mock
    PagamentoRepositoryPort pagamentos;

    @Mock
    MercadoPagoGatewayPort gateway;

    @Mock
    PagamentoEfeitos efeitos;

    @Mock
    AlertaFalhaPort alerta;

    CancelamentoPagamentosService service;
    UUID os = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new CancelamentoPagamentosService(orcamentos, pedidos, pagamentos, gateway, efeitos, alerta);
    }

    @Test
    void cancelaPedidoAguardandoNoGatewayEPagamentoManualPendente() {
        Orcamento orcamento = orcamento();
        PedidoPagamento pedido = aguardando(orcamento);
        Pagamento manual = Pagamento.criar(orcamento.getUuid(), orcamento.getValorTotal());
        when(pedidos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(pedido));
        when(pagamentos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(manual));

        service.cancelarNaoPagos(orcamento.getUuid());

        verify(gateway).cancelarPedido("ORD-1");
        assertEquals(StatusPedidoPagamento.CANCELADO, pedido.getStatus());
        assertEquals(StatusPagamento.CANCELADO, manual.getStatus());
        verify(pedidos).save(pedido);
        verify(pagamentos).save(manual);
    }

    @Test
    void naoMexeEmPedidoPagoNemEmPagamentoConfirmado() {
        Orcamento orcamento = orcamento();
        PedidoPagamento pago = aguardando(orcamento);
        pago.confirmarPagamento("accredited");
        Pagamento confirmado = Pagamento.criar(orcamento.getUuid(), orcamento.getValorTotal());
        confirmado.confirmar("ref");
        when(pedidos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(pago));
        when(pagamentos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(confirmado));

        service.cancelarNaoPagos(orcamento.getUuid());

        verify(gateway, never()).cancelarPedido(any());
        verify(pedidos, never()).save(any());
        verify(pagamentos, never()).save(any());
    }

    @Test
    void osCanceladaEstornaOPedidoPagoEPublicaEstorno() {
        Orcamento orcamento = orcamento();
        PedidoPagamento pago = aguardando(orcamento);
        pago.confirmarPagamento("accredited");
        when(orcamentos.findByOrdemServicoUuid(os)).thenReturn(List.of(orcamento));
        when(pedidos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(pago));
        when(pagamentos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.empty());

        service.cancelarOuEstornarDaOrdemServico(os);

        verify(gateway).estornarPedido("ORD-1");
        assertEquals(StatusPedidoPagamento.ESTORNADO, pago.getStatus());
        verify(efeitos).estornado(orcamento.getUuid(), os, pago.getUuid(), pago.getValor());
    }

    @Test
    void osCanceladaComPagamentoManualConfirmadoEmiteEstornoEAlertaARecepcao() {
        Orcamento orcamento = orcamento();
        Pagamento confirmado = Pagamento.criar(orcamento.getUuid(), orcamento.getValorTotal());
        confirmado.confirmar("ref");
        when(orcamentos.findByOrdemServicoUuid(os)).thenReturn(List.of(orcamento));
        when(pedidos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.empty());
        when(pagamentos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(confirmado));

        service.cancelarOuEstornarDaOrdemServico(os);

        verify(gateway, never()).estornarPedido(any());
        verify(efeitos).estornado(orcamento.getUuid(), os, confirmado.getUuid(), confirmado.getValor());
        verify(efeitos).estornoManualPendente(confirmado.getUuid(), os);
        verify(alerta).estornoManualPendente(os.toString());
    }

    @Test
    void osCanceladaSemPagamentoConfirmadoNaoGeraAlertaDeEstornoManual() {
        Orcamento orcamento = orcamento();
        Pagamento pendente = Pagamento.criar(orcamento.getUuid(), orcamento.getValorTotal());
        when(orcamentos.findByOrdemServicoUuid(os)).thenReturn(List.of(orcamento));
        when(pedidos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.empty());
        when(pagamentos.findByOrcamentoUuid(orcamento.getUuid())).thenReturn(Optional.of(pendente));

        service.cancelarOuEstornarDaOrdemServico(os);

        assertEquals(StatusPagamento.CANCELADO, pendente.getStatus());
        verify(alerta, never()).estornoManualPendente(any());
        verify(efeitos, never()).estornado(any(), any(), any(), any());
    }

    @Test
    void cancelamentoSemOrdemDeServicoFalhaAntesDeQualquerEfeito() {
        assertThrows(NullPointerException.class, () -> service.cancelarOuEstornarDaOrdemServico(null));

        verifyNoInteractions(orcamentos, pedidos, pagamentos, gateway, efeitos, alerta);
    }

    private Orcamento orcamento() {
        return Orcamento.criarInicial("Inicial", List.of(new ItemOrcamento("Serviço", new Quantidade(1),
                Dinheiro.de(new BigDecimal("50.00")))), os, UUID.randomUUID(), LocalDateTime.of(2026, 12, 20, 12, 0));
    }

    private PedidoPagamento aguardando(Orcamento orcamento) {
        PedidoPagamento pedido = PedidoPagamento.criar(orcamento.getUuid(), os, orcamento.getValorTotal(), "x");
        pedido.marcarAguardandoPagamento("ORD-1", "QR", "created");
        return pedido;
    }
}
