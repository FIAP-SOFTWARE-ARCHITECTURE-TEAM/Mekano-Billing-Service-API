package com.fiap.mekano.billing.application.service.pagamento;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.application.service.pagamento.PagamentoEfeitos;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PagamentoServiceTest {

    @Mock
    OrcamentoRepositoryPort orcamentoRepository;

    @Mock
    PagamentoRepositoryPort pagamentoRepository;

    @Mock
    PagamentoEfeitos outboxPort;

    @Mock
    PedidoPagamentoRepositoryPort pedidoRepository;

    PagamentoService service;

    @BeforeEach
    void setUp() {
        service = new PagamentoService(orcamentoRepository, pagamentoRepository, pedidoRepository, outboxPort);
    }

    @Test
    void iniciaPagamentoApenasParaOrcamentoAprovadoPeloTotalDoSnapshot() {
        Orcamento aprovado = orcamento(StatusOrcamento.APROVADO);
        when(orcamentoRepository.findByUuidForUpdate(aprovado.getUuid())).thenReturn(Optional.of(aprovado));
        when(pagamentoRepository.findByOrcamentoUuid(aprovado.getUuid())).thenReturn(Optional.empty());
        when(pagamentoRepository.save(any(Pagamento.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Pagamento pagamento = service.iniciar(aprovado.getUuid());

        assertEquals(aprovado.getUuid(), pagamento.getOrcamentoUuid());
        assertEquals(new BigDecimal("25.00"), pagamento.getValor().valor());
        assertEquals(StatusPagamento.AGUARDANDO_PAGAMENTO, pagamento.getStatus());
        verify(orcamentoRepository).findByUuidForUpdate(aprovado.getUuid());
        verify(pagamentoRepository).findByOrcamentoUuid(aprovado.getUuid());
        verify(pagamentoRepository).save(any(Pagamento.class));
        verifyNoMoreInteractions(orcamentoRepository, pagamentoRepository, outboxPort);
    }

    @Test
    void recusaInicioParaOrcamentoNaoAprovadoEOrcamentoAusente() {
        Orcamento pendente = orcamento(StatusOrcamento.PENDENTE);
        when(orcamentoRepository.findByUuidForUpdate(pendente.getUuid())).thenReturn(Optional.of(pendente));

        DomainException naoAprovado = assertThrows(
                DomainException.class,
                () -> service.iniciar(pendente.getUuid())
        );
        assertEquals(409, naoAprovado.getStatus());
        verify(pagamentoRepository, never()).save(any());

        UUID inexistente = UUID.randomUUID();
        when(orcamentoRepository.findByUuidForUpdate(inexistente)).thenReturn(Optional.empty());
        DomainException ausente = assertThrows(DomainException.class, () -> service.iniciar(inexistente));
        assertEquals(404, ausente.getStatus());
        verify(orcamentoRepository).findByUuidForUpdate(pendente.getUuid());
        verify(orcamentoRepository).findByUuidForUpdate(inexistente);
        verifyNoMoreInteractions(orcamentoRepository, pagamentoRepository, outboxPort);
    }

    @Test
    void inicioRepetidoRetornaPagamentoExistenteSemCriarOutro() {
        Orcamento aprovado = orcamento(StatusOrcamento.APROVADO);
        Pagamento existente = Pagamento.criar(aprovado.getUuid(), aprovado.getValorTotal());
        when(orcamentoRepository.findByUuidForUpdate(aprovado.getUuid())).thenReturn(Optional.of(aprovado));
        when(pagamentoRepository.findByOrcamentoUuid(aprovado.getUuid())).thenReturn(Optional.of(existente));

        assertSame(existente, service.iniciar(aprovado.getUuid()));

        verify(orcamentoRepository).findByUuidForUpdate(aprovado.getUuid());
        verify(pagamentoRepository).findByOrcamentoUuid(aprovado.getUuid());
        verify(pagamentoRepository, never()).save(any());
        verifyNoMoreInteractions(orcamentoRepository, pagamentoRepository, outboxPort);
    }

    @Test
    void consultaPagamentoEInformaAusenciaCom404() {
        Pagamento pagamento = Pagamento.criar(UUID.randomUUID(), Dinheiro.de(BigDecimal.TEN));
        when(pagamentoRepository.findByUuid(pagamento.getUuid())).thenReturn(Optional.of(pagamento));
        assertSame(pagamento, service.buscar(pagamento.getUuid()));

        UUID inexistente = UUID.randomUUID();
        when(pagamentoRepository.findByUuid(inexistente)).thenReturn(Optional.empty());
        DomainException exception = assertThrows(DomainException.class, () -> service.buscar(inexistente));
        assertEquals(404, exception.getStatus());
        verify(pagamentoRepository).findByUuid(pagamento.getUuid());
        verify(pagamentoRepository).findByUuid(inexistente);
        verifyNoMoreInteractions(pagamentoRepository, outboxPort, orcamentoRepository);
    }

    @Test
    void confirmacaoRepetidaComMesmaReferenciaNaoGravaEventoNovamente() {
        Pagamento confirmado = Pagamento.reconstituir(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Dinheiro.de(BigDecimal.TEN),
                StatusPagamento.CONFIRMADO,
                "ref-123",
                LocalDateTime.now().minusMinutes(5),
                LocalDateTime.now().minusMinutes(1)
        );
        when(pagamentoRepository.findByUuidForUpdate(confirmado.getUuid())).thenReturn(Optional.of(confirmado));

        assertSame(confirmado, service.confirmar(confirmado.getUuid(), " ref-123 "));

        verify(pagamentoRepository).findByUuidForUpdate(confirmado.getUuid());
        verify(pagamentoRepository, never()).save(any());
        verifyNoMoreInteractions(pagamentoRepository, outboxPort, orcamentoRepository);
    }

    @Test
    void conflitoDeReferenciaOuEstadoRetorna409() {
        Pagamento confirmado = Pagamento.reconstituir(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Dinheiro.de(BigDecimal.TEN),
                StatusPagamento.CONFIRMADO,
                "ref-original",
                LocalDateTime.now().minusMinutes(5),
                LocalDateTime.now().minusMinutes(1)
        );
        Pagamento cancelado = Pagamento.reconstituir(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Dinheiro.de(BigDecimal.TEN),
                StatusPagamento.CANCELADO,
                null,
                LocalDateTime.now(),
                null
        );
        when(pagamentoRepository.findByUuidForUpdate(confirmado.getUuid())).thenReturn(Optional.of(confirmado));
        when(pagamentoRepository.findByUuidForUpdate(cancelado.getUuid())).thenReturn(Optional.of(cancelado));

        DomainException referencia = assertThrows(
                DomainException.class,
                () -> service.confirmar(confirmado.getUuid(), "ref-diferente")
        );
        DomainException estado = assertThrows(
                DomainException.class,
                () -> service.confirmar(cancelado.getUuid(), "ref-nova")
        );

        assertEquals(409, referencia.getStatus());
        assertEquals(409, estado.getStatus());
        verify(pagamentoRepository).findByUuidForUpdate(confirmado.getUuid());
        verify(pagamentoRepository).findByUuidForUpdate(cancelado.getUuid());
        verify(pagamentoRepository, never()).save(any());
        verifyNoMoreInteractions(pagamentoRepository, outboxPort, orcamentoRepository);
    }

    @Test
    void confirmacaoAusenteRetorna404() {
        UUID inexistente = UUID.randomUUID();
        when(pagamentoRepository.findByUuidForUpdate(inexistente)).thenReturn(Optional.empty());

        DomainException exception = assertThrows(
                DomainException.class,
                () -> service.confirmar(inexistente, "ref-123")
        );

        assertEquals(404, exception.getStatus());
        verify(pagamentoRepository).findByUuidForUpdate(inexistente);
        verifyNoMoreInteractions(pagamentoRepository, outboxPort, orcamentoRepository);
    }

    @Test
    void persisteConfirmacaoEPropagaFalhaAoRegistrarOutbox() {
        Pagamento pagamento = Pagamento.criar(UUID.randomUUID(), Dinheiro.de(BigDecimal.TEN));
        RuntimeException falhaOutbox = new RuntimeException("outbox indisponível");
        when(pagamentoRepository.findByUuidForUpdate(pagamento.getUuid())).thenReturn(Optional.of(pagamento));
        when(pagamentoRepository.save(pagamento)).thenAnswer(invocation -> invocation.getArgument(0));
        org.mockito.Mockito.doThrow(falhaOutbox).when(outboxPort).confirmado(any(), any(), any(), any(), any());

        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> service.confirmar(pagamento.getUuid(), "manual-ref-1")
        );

        assertSame(falhaOutbox, exception);
        assertEquals(StatusPagamento.CONFIRMADO, pagamento.getStatus());
        verify(pagamentoRepository).findByUuidForUpdate(pagamento.getUuid());
        verify(pagamentoRepository).save(pagamento);
        verify(outboxPort).confirmado(any(), any(), any(), any(), any());
        verifyNoMoreInteractions(pagamentoRepository, outboxPort, orcamentoRepository);
    }

    @Test
    void confirmacaoBemSucedidaRegistraEventoUmaVez() {
        Pagamento pagamento = Pagamento.criar(UUID.randomUUID(), Dinheiro.de(BigDecimal.TEN));
        when(pagamentoRepository.findByUuidForUpdate(pagamento.getUuid())).thenReturn(Optional.of(pagamento));
        when(pagamentoRepository.save(pagamento)).thenAnswer(invocation -> invocation.getArgument(0));

        Pagamento confirmado = service.confirmar(pagamento.getUuid(), " manual-ref-2 ");

        assertEquals(StatusPagamento.CONFIRMADO, confirmado.getStatus());
        assertEquals("manual-ref-2", confirmado.getReferenciaExterna());
        verify(pagamentoRepository).findByUuidForUpdate(pagamento.getUuid());
        verify(pagamentoRepository).save(pagamento);
        verify(outboxPort).confirmado(any(), any(), any(), any(), any());
        verifyNoMoreInteractions(pagamentoRepository, outboxPort, orcamentoRepository);
    }

    private Orcamento orcamento(StatusOrcamento status) {
        Orcamento orcamento = Orcamento.criar("Revisão", itens());
        if (status == StatusOrcamento.APROVADO) {
            orcamento.aprovar();
        } else if (status == StatusOrcamento.REPROVADO) {
            orcamento.reprovar();
        } else if (status == StatusOrcamento.EXPIRADO) {
            orcamento.expirar(LocalDateTime.now().plusHours(73));
        }
        return orcamento;
    }

    private List<ItemOrcamento> itens() {
        return List.of(new ItemOrcamento(
                "Mão de obra",
                new Quantidade(2),
                Dinheiro.de(new BigDecimal("12.50"))
        ));
    }
}
