package com.fiap.mekano.billing.application.service.entrega;

import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EntregaLiberadaServiceTest {

    static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 20, 12, 0);

    @Mock
    OrcamentoRepositoryPort orcamentos;

    @Mock
    PedidoPagamentoRepositoryPort pedidos;

    @Mock
    PagamentoRepositoryPort pagamentos;

    EntregaLiberadaService service;
    UUID os = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new EntregaLiberadaService(orcamentos, pedidos, pagamentos);
        lenient().when(pedidos.findByOrcamentoUuid(org.mockito.ArgumentMatchers.any())).thenReturn(Optional.empty());
        lenient().when(pagamentos.findByOrcamentoUuid(org.mockito.ArgumentMatchers.any())).thenReturn(Optional.empty());
    }

    @Test
    void semOsOuSemOrcamentoAprovadoNaoLibera() {
        assertFalse(service.entregaLiberada(null));
        when(orcamentos.findByOrdemServicoUuid(os)).thenReturn(List.of(inicial(false)));
        assertFalse(service.entregaLiberada(os));
    }

    @Test
    void originalAprovadoEPagoPorPedidoLibera() {
        Orcamento inicial = inicial(true);
        when(orcamentos.findByOrdemServicoUuid(os)).thenReturn(List.of(inicial));
        when(pedidos.findByOrcamentoUuid(inicial.getUuid())).thenReturn(Optional.of(pedidoPago(inicial)));

        assertTrue(service.entregaLiberada(os));
    }

    @Test
    void adendoAprovadoSemPagamentoBloqueiaAEntrega() {
        Orcamento inicial = inicial(true);
        Orcamento adendo = Orcamento.emitirAdendo(inicial, "Adendo", itens(), AGORA);
        adendo.aprovar();
        when(orcamentos.findByOrdemServicoUuid(os)).thenReturn(List.of(inicial, adendo));
        when(pedidos.findByOrcamentoUuid(inicial.getUuid())).thenReturn(Optional.of(pedidoPago(inicial)));

        assertFalse(service.entregaLiberada(os));
    }

    @Test
    void adendoPendenteNaoBloqueiaEPagamentoManualConfirmadoConta() {
        Orcamento inicial = inicial(true);
        Orcamento adendoPendente = Orcamento.emitirAdendo(inicial, "Adendo", itens(), AGORA);
        Orcamento adendoPago = Orcamento.emitirAdendo(inicial, "Outro", itens(), AGORA);
        adendoPago.aprovar();
        when(orcamentos.findByOrdemServicoUuid(os)).thenReturn(List.of(inicial, adendoPendente, adendoPago));
        when(pedidos.findByOrcamentoUuid(inicial.getUuid())).thenReturn(Optional.of(pedidoPago(inicial)));
        Pagamento manual = Pagamento.criar(adendoPago.getUuid(), adendoPago.getValorTotal());
        manual.confirmar("manual-1");
        when(pagamentos.findByOrcamentoUuid(adendoPago.getUuid())).thenReturn(Optional.of(manual));

        assertTrue(service.entregaLiberada(os));
    }

    private Orcamento inicial(boolean aprovado) {
        Orcamento orcamento = Orcamento.criarInicial("Inicial", itens(), os, UUID.randomUUID(), AGORA);
        if (aprovado) {
            orcamento.aprovar();
        }
        return orcamento;
    }

    private PedidoPagamento pedidoPago(Orcamento orcamento) {
        PedidoPagamento pedido = PedidoPagamento.criar(orcamento.getUuid(), os, orcamento.getValorTotal(), "Serviço");
        pedido.marcarAguardandoPagamento("ORD-" + orcamento.getUuid(), "QR", "created");
        pedido.confirmarPagamento("accredited");
        return pedido;
    }

    private List<ItemOrcamento> itens() {
        return List.of(new ItemOrcamento("Serviço", new Quantidade(1), Dinheiro.de(new BigDecimal("50.00"))));
    }
}
