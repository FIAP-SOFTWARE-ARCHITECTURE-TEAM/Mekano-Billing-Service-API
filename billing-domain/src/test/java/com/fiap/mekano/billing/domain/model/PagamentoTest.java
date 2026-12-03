package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("Pagamento")
class PagamentoTest {

    @Test
    @DisplayName("confirma pagamento pendente e produz evento de domínio")
    void deveConfirmarPagamentoEProduzirEvento() {
        UUID orcamentoUuid = UUID.randomUUID();
        Pagamento pagamento = Pagamento.criar(orcamentoUuid, Dinheiro.de(new BigDecimal("125.50")));

        PagamentoConfirmadoEvent evento = pagamento.confirmar("  gateway-transaction-123  ");

        assertEquals(StatusPagamento.CONFIRMADO, pagamento.getStatus());
        assertEquals(orcamentoUuid, pagamento.getOrcamentoUuid());
        assertEquals("gateway-transaction-123", pagamento.getReferenciaExterna());
        assertEquals(pagamento.getUuid(), evento.pagamentoUuid());
        assertEquals(orcamentoUuid, evento.orcamentoUuid());
        assertEquals("gateway-transaction-123", evento.referenciaExterna());
        assertEquals(new BigDecimal("125.50"), evento.valor().valor());
        assertNotNull(evento.confirmadoEm());
    }

    @Test
    @DisplayName("pagamento requer orçamento e valor estritamente positivo")
    void rejeitaReferenciasOuValoresInvalidos() {
        assertThrows(DomainException.class, () -> Pagamento.criar(null, Dinheiro.de(BigDecimal.ONE)));
        assertThrows(DomainException.class, () -> Pagamento.criar(UUID.randomUUID(), Dinheiro.zero()));
        assertThrows(DomainException.class, () -> Pagamento.criar(
                UUID.randomUUID(), Dinheiro.de(new BigDecimal("-0.01"))));
        assertThrows(DomainException.class, () -> Pagamento.criar(UUID.randomUUID(), null));

        Pagamento pagamento = Pagamento.criar(UUID.randomUUID(), Dinheiro.de(BigDecimal.ONE));
        assertThrows(DomainException.class, () -> pagamento.confirmar(" "));
        assertEquals(StatusPagamento.AGUARDANDO_PAGAMENTO, pagamento.getStatus());
    }

    @Test
    @DisplayName("cancelamento só é permitido enquanto aguarda pagamento")
    void cancelamentoEncerraPagamentoPendente() {
        Pagamento cancelado = Pagamento.criar(UUID.randomUUID(), Dinheiro.de(BigDecimal.ONE));
        cancelado.cancelar();

        assertEquals(StatusPagamento.CANCELADO, cancelado.getStatus());
        assertThrows(DomainException.class, cancelado::cancelar);
        assertThrows(DomainException.class, () -> cancelado.confirmar("transacao-1"));

        Pagamento confirmado = Pagamento.criar(UUID.randomUUID(), Dinheiro.de(BigDecimal.ONE));
        confirmado.confirmar("transacao-2");
        assertThrows(DomainException.class, confirmado::cancelar);
        assertThrows(DomainException.class, () -> confirmado.confirmar("transacao-3"));
    }

    @Test
    @DisplayName("reconstituição rejeita dados parciais de confirmação")
    void rejeitaEstadoConfirmadoSemMetadados() {
        assertThrows(DomainException.class, () -> Pagamento.reconstituir(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Dinheiro.de(BigDecimal.ONE),
                StatusPagamento.CONFIRMADO,
                null,
                java.time.LocalDateTime.now(),
                null
        ));
    }
}
