package com.fiap.mekano.billing.application.service.orcamento;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrcamentoServiceTest {

    @Mock
    OrcamentoRepositoryPort repository;

    OrcamentoService service;

    @BeforeEach
    void setUp() {
        service = new OrcamentoService(repository);
    }

    @Test
    void criaSnapshotSemConsultarDependenciasExternas() {
        UUID osUuid = UUID.randomUUID();
        var command = new CreateOrcamentoCommand(" Revisão ", itens(), osUuid);
        when(repository.save(any(Orcamento.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Orcamento criado = service.criar(command);

        assertEquals("Revisão", criado.getDescricao());
        assertEquals(osUuid, criado.getOrdemServicoUuid());
        assertEquals(new BigDecimal("25.00"), criado.getValorTotal().valor());
        assertEquals(StatusOrcamento.PENDENTE, criado.getStatus());
        verify(repository).save(any(Orcamento.class));
    }

    @Test
    void consultaPorUuidEInformaAusenciaCom404() {
        Orcamento orcamento = Orcamento.criar("Revisão", itens());
        when(repository.findByUuid(orcamento.getUuid())).thenReturn(Optional.of(orcamento));
        assertSame(orcamento, service.buscar(orcamento.getUuid()));

        UUID inexistente = UUID.randomUUID();
        when(repository.findByUuid(inexistente)).thenReturn(Optional.empty());
        DomainException exception = assertThrows(DomainException.class, () -> service.buscar(inexistente));
        assertEquals(404, exception.getStatus());
    }

    @Test
    void aprovaEReprovaComReplayIdempotente() {
        Orcamento aprovado = Orcamento.criar("Revisão", itens());
        when(repository.findByUuid(aprovado.getUuid())).thenReturn(Optional.of(aprovado));
        when(repository.save(aprovado)).thenAnswer(invocation -> invocation.getArgument(0));

        assertSame(aprovado, service.aprovar(aprovado.getUuid()));
        assertSame(aprovado, service.aprovar(aprovado.getUuid()));
        assertEquals(StatusOrcamento.APROVADO, aprovado.getStatus());
        verify(repository).save(aprovado);

        Orcamento reprovado = Orcamento.criar("Freios", itens());
        when(repository.findByUuid(reprovado.getUuid())).thenReturn(Optional.of(reprovado));
        when(repository.save(reprovado)).thenAnswer(invocation -> invocation.getArgument(0));

        assertSame(reprovado, service.reprovar(reprovado.getUuid()));
        assertSame(reprovado, service.reprovar(reprovado.getUuid()));
        assertEquals(StatusOrcamento.REPROVADO, reprovado.getStatus());
        verify(repository).save(reprovado);
    }

    @Test
    void naoAprovaOuReprovaOrcamentoVencido() {
        UUID uuid = UUID.randomUUID();
        UUID osUuid = UUID.randomUUID();
        LocalDateTime agora = LocalDateTime.now();
        Orcamento vencido = Orcamento.reconstituir(
                uuid,
                osUuid,
                "Revisão",
                itens(),
                Dinheiro.de(new BigDecimal("25.00")),
                StatusOrcamento.PENDENTE,
                agora.minusHours(80),
                agora.minusHours(8)
        );
        when(repository.findByUuid(uuid)).thenReturn(Optional.of(vencido));

        DomainException exception = assertThrows(DomainException.class, () -> service.aprovar(uuid));
        DomainException reprovaException = assertThrows(DomainException.class, () -> service.reprovar(uuid));

        assertEquals(422, exception.getStatus());
        assertEquals(422, reprovaException.getStatus());
        assertEquals(StatusOrcamento.PENDENTE, vencido.getStatus());
        verify(repository, never()).save(any());
    }

    @Test
    void recusaTransicaoIncompativelComEstado() {
        Orcamento aprovado = Orcamento.criar("Revisão", itens());
        aprovado.aprovar();
        when(repository.findByUuid(aprovado.getUuid())).thenReturn(Optional.of(aprovado));

        DomainException exception = assertThrows(
                DomainException.class,
                () -> service.reprovar(aprovado.getUuid())
        );

        assertEquals(422, exception.getStatus());
        verify(repository, never()).save(any());
    }

    private List<ItemOrcamento> itens() {
        return List.of(new ItemOrcamento(
                "Mão de obra",
                new Quantidade(2),
                Dinheiro.de(new BigDecimal("12.50"))
        ));
    }
}
