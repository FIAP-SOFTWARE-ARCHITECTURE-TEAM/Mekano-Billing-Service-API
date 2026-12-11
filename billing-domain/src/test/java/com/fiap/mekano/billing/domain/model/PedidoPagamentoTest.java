package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PedidoPagamentoTest {

    private static final Dinheiro VALOR = new Dinheiro(new BigDecimal("150.00"));

    @Test
    void criaPedidoPendenteComReferenciaEChaveIdempotentes() {
        UUID orcamentoUuid = UUID.randomUUID();
        UUID ordemServicoUuid = UUID.randomUUID();

        PedidoPagamento pedido = PedidoPagamento.criar(orcamentoUuid, ordemServicoUuid, VALOR, "Serviço");

        assertEquals(StatusPedidoPagamento.PENDENTE, pedido.getStatus());
        assertEquals(orcamentoUuid, pedido.getOrcamentoUuid());
        assertEquals(ordemServicoUuid, pedido.getOrdemServicoUuid());
        assertEquals("MEKANO_" + pedido.getUuid(), pedido.getExternalReference());
        assertEquals(pedido.getExternalReference(), pedido.getIdempotencyKey());
        assertNotNull(pedido.getExpiraEm());
        assertNotNull(pedido.getAtualizadoEm());
        assertNull(pedido.getQrData());
    }

    @Test
    void transicionaParaAguardandoPagamentoEFalhaPermitindoRetentativa() {
        PedidoPagamento pedido = PedidoPagamento.criar(
                UUID.randomUUID(), UUID.randomUUID(), VALOR, "Serviço");

        pedido.marcarFalha("timeout");
        assertEquals(StatusPedidoPagamento.FALHA, pedido.getStatus());
        assertEquals("timeout", pedido.getErroMensagem());

        pedido.marcarAguardandoPagamento("ORD-1", "QR-DATA", "created");
        assertEquals(StatusPedidoPagamento.AGUARDANDO_PAGAMENTO, pedido.getStatus());
        assertEquals("ORD-1", pedido.getMercadoPagoOrderId());
        assertEquals("QR-DATA", pedido.getQrData());
        assertNull(pedido.getErroMensagem());
    }

    @Test
    void sincronizacaoSemQrPreservaCodigoJaArmazenado() {
        PedidoPagamento pedido = PedidoPagamento.criar(
                UUID.randomUUID(), UUID.randomUUID(), VALOR, "Serviço");
        pedido.marcarAguardandoPagamento("ORD-1", "QR-ORIGINAL", "created");

        pedido.marcarAguardandoPagamento("ORD-1", null, "in_process");

        assertEquals("QR-ORIGINAL", pedido.getQrData());
        assertEquals("in_process", pedido.getStatusDetail());
    }

    @Test
    void confirmaPagamentoEProduzEventoComOrdemDeServico() {
        UUID ordemServicoUuid = UUID.randomUUID();
        PedidoPagamento pedido = PedidoPagamento.criar(
                UUID.randomUUID(), ordemServicoUuid, VALOR, "Serviço");
        pedido.marcarAguardandoPagamento("ORD-1", "QR-DATA", "created");

        PagamentoConfirmadoEvent evento = pedido.confirmarPagamento("accredited");

        assertNotNull(evento);
        assertEquals(pedido.getUuid(), evento.pagamentoUuid());
        assertEquals(ordemServicoUuid, evento.ordemServicoUuid());
        assertEquals(pedido.getExternalReference(), evento.referenciaExterna());
        assertEquals(StatusPedidoPagamento.PAGO, pedido.getStatus());
        assertNotNull(pedido.getPagoEm());
        assertNull(pedido.confirmarPagamento("accredited"));
    }

    @Test
    void reconstituiPedidoEstornadoComDadosDePagamento() {
        UUID uuid = UUID.randomUUID();
        LocalDateTime agora = LocalDateTime.now();
        PedidoPagamento pedido = PedidoPagamento.reconstituir(
                uuid,
                UUID.randomUUID(),
                UUID.randomUUID(),
                VALOR,
                "Serviço",
                "MEKANO_" + uuid,
                "MEKANO_" + uuid,
                StatusPedidoPagamento.ESTORNADO,
                "ORD-1",
                "QR-ORIGINAL",
                "refunded",
                null,
                agora,
                agora,
                agora,
                agora.plusHours(24),
                agora);

        assertEquals(StatusPedidoPagamento.ESTORNADO, pedido.getStatus());
        assertNotNull(pedido.getPagoEm());
    }

    @Test
    void rejeitaTransicoesInvalidas() {
        PedidoPagamento pedido = PedidoPagamento.criar(
                UUID.randomUUID(), UUID.randomUUID(), VALOR, "Serviço");

        assertThrows(DomainException.class, () -> pedido.confirmarPagamento("accredited"));
        assertThrows(DomainException.class, pedido::marcarExpirado);
        assertThrows(DomainException.class, pedido::marcarEstornado);

        pedido.marcarCancelado();
        assertEquals(StatusPedidoPagamento.CANCELADO, pedido.getStatus());
        assertThrows(DomainException.class,
                () -> pedido.marcarAguardandoPagamento("ORD-1", "QR", "created"));
    }
}
