package com.fiap.mekano.billing.application.service.orcamento;

import com.fiap.mekano.billing.application.service.pagamento.CancelamentoPagamentosService;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.TipoOrcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefazerOrcamentoServiceTest {

    static final Instant AGORA = Instant.parse("2026-12-20T12:00:00Z");
    static final LocalDateTime AGORA_LOCAL = LocalDateTime.ofInstant(AGORA, ZoneOffset.UTC);

    @Mock
    OrcamentoRepositoryPort repository;

    @Mock
    CancelamentoPagamentosService cancelamento;

    @Mock
    OrcamentoNotificador notificador;

    RefazerOrcamentoService service;
    UUID os = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new RefazerOrcamentoService(repository, cancelamento, notificador,
                Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    @Test
    void inicialCancelaOAprovadoEGeraNovoSemEventoDeReprovacao() {
        Orcamento aprovado = aprovado();
        when(repository.findByUuidForUpdate(aprovado.getUuid())).thenReturn(Optional.of(aprovado));
        when(repository.save(any(Orcamento.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.refazer(UUID.randomUUID(), os, aprovado.getUuid(), TipoOrcamento.INICIAL);

        assertEquals(StatusOrcamento.CANCELADO, aprovado.getStatus());
        ArgumentCaptor<Orcamento> salvos = ArgumentCaptor.forClass(Orcamento.class);
        InOrder ordem = Mockito.inOrder(repository);
        ordem.verify(repository).save(aprovado);
        ordem.verify(repository).save(salvos.capture());
        Orcamento novo = salvos.getValue();
        assertEquals(StatusOrcamento.PENDENTE, novo.getStatus());
        assertEquals(AGORA_LOCAL.plusHours(72), novo.getExpiraEm());
        assertEquals(novo.getUuid(), aprovado.getSubstituidoPorUuid());
        verify(cancelamento).cancelarNaoPagos(aprovado.getUuid());
        verify(notificador).gerado(novo, aprovado.getUuid());
        verify(notificador, never()).reprovado(any());
        verify(notificador, never()).expirado(any());
    }

    @Test
    void adendoVoltaAPendenteComPrazoRecomecandoECancelaCobrancaNaoPaga() {
        Orcamento origem = aprovado();
        Orcamento adendo = Orcamento.emitirAdendo(origem, "Adendo", itens(), AGORA_LOCAL.minusHours(60));
        adendo.aprovar();
        when(repository.findByUuidForUpdate(adendo.getUuid())).thenReturn(Optional.of(adendo));
        UUID eventId = UUID.randomUUID();

        service.refazer(eventId, os, adendo.getUuid(), TipoOrcamento.ADENDO);

        assertEquals(StatusOrcamento.PENDENTE, adendo.getStatus());
        assertEquals(AGORA_LOCAL.plusHours(72), adendo.getExpiraEm());
        verify(repository).save(adendo);
        verify(cancelamento).cancelarNaoPagos(adendo.getUuid());
        verify(notificador).reavisarGerado(adendo, eventId);
    }

    @Test
    void recusaOrcamentoInexistenteOuDeOutraOsOuTipoDivergente() {
        UUID inexistente = UUID.randomUUID();
        when(repository.findByUuidForUpdate(inexistente)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(DomainException.class,
                () -> service.refazer(UUID.randomUUID(), os, inexistente, TipoOrcamento.INICIAL)).getStatus());

        Orcamento aprovado = aprovado();
        when(repository.findByUuidForUpdate(aprovado.getUuid())).thenReturn(Optional.of(aprovado));
        assertEquals(409, assertThrows(DomainException.class, () -> service.refazer(
                UUID.randomUUID(), UUID.randomUUID(), aprovado.getUuid(), TipoOrcamento.INICIAL)).getStatus());
        assertEquals(409, assertThrows(DomainException.class, () -> service.refazer(
                UUID.randomUUID(), os, aprovado.getUuid(), TipoOrcamento.ADENDO)).getStatus());
        verify(repository, never()).save(any());
    }

    private Orcamento aprovado() {
        Orcamento orcamento = Orcamento.criarInicial("Inicial", itens(), os, UUID.randomUUID(),
                AGORA_LOCAL.minusHours(24));
        orcamento.aprovar();
        return orcamento;
    }

    private List<ItemOrcamento> itens() {
        return List.of(new ItemOrcamento("Serviço", new Quantidade(1), Dinheiro.de(new BigDecimal("10.00"))));
    }
}
