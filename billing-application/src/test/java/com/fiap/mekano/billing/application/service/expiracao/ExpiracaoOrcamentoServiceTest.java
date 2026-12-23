package com.fiap.mekano.billing.application.service.expiracao;

import com.fiap.mekano.billing.application.service.orcamento.OrcamentoNotificador;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpiracaoOrcamentoServiceTest {

    static final Instant AGORA = Instant.parse("2026-12-20T12:00:00Z");
    static final LocalDateTime AGORA_LOCAL = LocalDateTime.ofInstant(AGORA, ZoneOffset.UTC);

    @Mock
    OrcamentoRepositoryPort repository;

    @Mock
    OrcamentoNotificador notificador;

    @Test
    void expiraOsPendentesVencidosEPublicaOrcamentoExpirado() {
        Orcamento inicial = Orcamento.criarInicial("Inicial", itens(), UUID.randomUUID(), UUID.randomUUID(),
                AGORA_LOCAL.minusHours(73));
        Orcamento adendoOrigem = Orcamento.criarInicial("Origem", itens(), UUID.randomUUID(), UUID.randomUUID(),
                AGORA_LOCAL.minusHours(100));
        adendoOrigem.aprovar();
        Orcamento adendo = Orcamento.emitirAdendo(adendoOrigem, "Adendo", itens(), AGORA_LOCAL.minusHours(72));
        when(repository.findPendentesVencidosForUpdate(AGORA_LOCAL, ExpiracaoOrcamentoService.LOTE_MAXIMO))
                .thenReturn(List.of(inicial, adendo));
        when(repository.save(any(Orcamento.class))).thenAnswer(invocation -> invocation.getArgument(0));

        int total = servico().expirarVencidos();

        assertEquals(2, total);
        assertEquals(StatusOrcamento.EXPIRADO, inicial.getStatus());
        assertEquals(StatusOrcamento.EXPIRADO, adendo.getStatus());
        verify(notificador).expirado(inicial);
        verify(notificador).expirado(adendo);
    }

    @Test
    void semVencidosNaoFazNada() {
        when(repository.findPendentesVencidosForUpdate(AGORA_LOCAL, ExpiracaoOrcamentoService.LOTE_MAXIMO))
                .thenReturn(List.of());

        assertEquals(0, servico().expirarVencidos());
        verify(repository, never()).save(any());
        verify(notificador, never()).expirado(any());
    }

    private ExpiracaoOrcamentoService servico() {
        return new ExpiracaoOrcamentoService(repository, notificador, Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    private List<ItemOrcamento> itens() {
        return List.of(new ItemOrcamento("Serviço", new Quantidade(1), Dinheiro.de(new BigDecimal("10.00"))));
    }
}
