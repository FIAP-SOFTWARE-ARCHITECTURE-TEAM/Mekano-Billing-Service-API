package com.fiap.mekano.billing.application.service.orcamento;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.TipoOrcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.OrdemServicoConsultaPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrcamentoServiceTest {

    static final Instant AGORA = Instant.parse("2026-12-20T12:00:00Z");

    @Mock
    OrcamentoRepositoryPort repository;

    @Mock
    OrdemServicoConsultaPort ordemServico;

    @Mock
    OrcamentoNotificador notificador;

    OrcamentoService service;

    @BeforeEach
    void setUp() {
        service = new OrcamentoService(repository, ordemServico, notificador, Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    @Test
    void criaOrcamentoComPrazoDe72HorasEPublicaOrcamentoGerado() {
        UUID osUuid = UUID.randomUUID();
        UUID clienteUuid = UUID.randomUUID();
        when(ordemServico.consultar(osUuid)).thenReturn(Optional.of(
                new OrdemServicoConsultaPort.OrdemServicoConsultada(osUuid, clienteUuid)));
        when(repository.findVigenteInicialPorOrdemServico(osUuid)).thenReturn(Optional.empty());
        when(repository.save(any(Orcamento.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Orcamento criado = service.criar(new CreateOrcamentoCommand(" Revisão ", itens(), osUuid));

        assertEquals("Revisão", criado.getDescricao());
        assertEquals(osUuid, criado.getOrdemServicoUuid());
        assertEquals(clienteUuid, criado.getClienteUuid());
        assertEquals(new BigDecimal("25.00"), criado.getValorTotal().valor());
        assertEquals(StatusOrcamento.PENDENTE, criado.getStatus());
        assertEquals(LocalDateTime.of(2026, 12, 23, 12, 0), criado.getExpiraEm());
        verify(notificador).gerado(criado, null);
        verify(ordemServico, org.mockito.Mockito.times(1)).consultar(osUuid);
    }

    @Test
    void resolveOClienteDaOsPelosOrcamentosOuVazioSeNenhumTemCliente() {
        UUID osUuid = UUID.randomUUID();
        UUID clienteUuid = UUID.randomUUID();
        Orcamento semCliente = Orcamento.criar("A", itens(), osUuid);
        Orcamento comCliente = Orcamento.criarInicial("B", itens(), osUuid, clienteUuid, LocalDateTime.of(2026, 12, 20, 12, 0));
        when(repository.findByOrdemServicoUuid(osUuid)).thenReturn(java.util.List.of(semCliente, comCliente));
        assertEquals(Optional.of(clienteUuid), service.clienteDaOrdemServico(osUuid));

        UUID outra = UUID.randomUUID();
        when(repository.findByOrdemServicoUuid(outra)).thenReturn(java.util.List.of(semCliente));
        assertEquals(Optional.empty(), service.clienteDaOrdemServico(outra));
    }

    @Test
    void criaOrcamentoAvulsoSemConsultarAOs() {
        when(repository.save(any(Orcamento.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Orcamento criado = service.criar(new CreateOrcamentoCommand("Avulso", itens(), null));

        assertEquals(null, criado.getExpiraEm());
        verifyNoInteractions(ordemServico);
    }

    @Test
    void recusaOsInexistenteCom404EOrcamentoVigenteCom409() {
        UUID inexistente = UUID.randomUUID();
        when(ordemServico.consultar(inexistente)).thenReturn(Optional.empty());
        DomainException naoExiste = assertThrows(DomainException.class,
                () -> service.criar(new CreateOrcamentoCommand("X", itens(), inexistente)));
        assertEquals(404, naoExiste.getStatus());

        UUID comVigente = UUID.randomUUID();
        when(ordemServico.consultar(comVigente)).thenReturn(Optional.of(
                new OrdemServicoConsultaPort.OrdemServicoConsultada(comVigente, UUID.randomUUID())));
        when(repository.findVigenteInicialPorOrdemServico(comVigente))
                .thenReturn(Optional.of(Orcamento.criar("Vigente", itens(), comVigente)));
        DomainException conflito = assertThrows(DomainException.class,
                () -> service.criar(new CreateOrcamentoCommand("Outro", itens(), comVigente)));
        assertEquals(409, conflito.getStatus());
        verify(repository, never()).save(any());
    }

    @Test
    void emiteAdendoSoComItensNovosParaOrcamentoAprovado() {
        UUID osUuid = UUID.randomUUID();
        Orcamento origem = Orcamento.criar("Original", itens(), osUuid);
        origem.aprovar();
        when(repository.findByUuidForUpdate(origem.getUuid())).thenReturn(Optional.of(origem));
        when(repository.save(any(Orcamento.class))).thenAnswer(invocation -> invocation.getArgument(0));
        List<ItemOrcamento> novos = List.of(new ItemOrcamento("Pastilha", new Quantidade(1),
                Dinheiro.de(new BigDecimal("80.00"))));

        Orcamento adendo = service.emitirAdendo(origem.getUuid(), "Adendo", novos);

        assertEquals(TipoOrcamento.ADENDO, adendo.getTipo());
        assertEquals(origem.getUuid(), adendo.getOrcamentoOrigemUuid());
        assertEquals(new BigDecimal("80.00"), adendo.getValorTotal().valor());
        assertEquals(LocalDateTime.of(2026, 12, 23, 12, 0), adendo.getExpiraEm());
        verify(notificador).gerado(adendo, null);
    }

    @Test
    void adendoExigeOrcamentoOriginalAprovadoEExistente() {
        Orcamento pendente = Orcamento.criar("Original", itens(), UUID.randomUUID());
        when(repository.findByUuidForUpdate(pendente.getUuid())).thenReturn(Optional.of(pendente));
        DomainException naoAprovado = assertThrows(DomainException.class,
                () -> service.emitirAdendo(pendente.getUuid(), "Adendo", itens()));
        assertEquals(409, naoAprovado.getStatus());

        UUID inexistente = UUID.randomUUID();
        when(repository.findByUuidForUpdate(inexistente)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(DomainException.class,
                () -> service.emitirAdendo(inexistente, "Adendo", itens())).getStatus());
        verify(repository, never()).save(any());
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
    void aprovaComReplayIdempotenteEPublicaUmaVez() {
        Orcamento aprovado = Orcamento.criar("Revisão", itens());
        when(repository.findByUuidForUpdate(aprovado.getUuid())).thenReturn(Optional.of(aprovado));
        when(repository.save(aprovado)).thenAnswer(invocation -> invocation.getArgument(0));

        assertSame(aprovado, service.aprovar(aprovado.getUuid()));
        assertSame(aprovado, service.aprovar(aprovado.getUuid()));

        assertEquals(StatusOrcamento.APROVADO, aprovado.getStatus());
        verify(repository).save(aprovado);
        verify(notificador).aprovado(aprovado);
    }

    @Test
    void reprovaComMotivoOpcionalECompReplayIdempotente() {
        Orcamento reprovado = Orcamento.criar("Freios", itens());
        when(repository.findByUuidForUpdate(reprovado.getUuid())).thenReturn(Optional.of(reprovado));
        when(repository.save(reprovado)).thenAnswer(invocation -> invocation.getArgument(0));

        assertSame(reprovado, service.reprovar(reprovado.getUuid(), "  Caro demais"));
        assertSame(reprovado, service.reprovar(reprovado.getUuid(), null));

        assertEquals(StatusOrcamento.REPROVADO, reprovado.getStatus());
        assertEquals("Caro demais", reprovado.getMotivoReprovacao());
        verify(repository).save(reprovado);
        verify(notificador).reprovado(reprovado);
    }

    @Test
    void reprovaSemMotivo() {
        Orcamento orcamento = Orcamento.criar("Freios", itens());
        when(repository.findByUuidForUpdate(orcamento.getUuid())).thenReturn(Optional.of(orcamento));
        when(repository.save(orcamento)).thenAnswer(invocation -> invocation.getArgument(0));

        service.reprovar(orcamento.getUuid(), " ");

        assertEquals(null, orcamento.getMotivoReprovacao());
    }

    @Test
    void naoAprovaOuReprovaOrcamentoVencidoCom409() {
        UUID uuid = UUID.randomUUID();
        LocalDateTime agora = LocalDateTime.ofInstant(AGORA, ZoneOffset.UTC);
        Orcamento vencido = Orcamento.reconstituir(
                uuid, UUID.randomUUID(), "Revisão", itens(), Dinheiro.de(new BigDecimal("25.00")),
                StatusOrcamento.PENDENTE, agora.minusHours(80), agora.minusHours(8));
        when(repository.findByUuidForUpdate(uuid)).thenReturn(Optional.of(vencido));

        DomainException aprova = assertThrows(DomainException.class, () -> service.aprovar(uuid));
        DomainException reprova = assertThrows(DomainException.class, () -> service.reprovar(uuid, null));

        assertEquals(409, aprova.getStatus());
        assertEquals(409, reprova.getStatus());
        assertEquals(StatusOrcamento.PENDENTE, vencido.getStatus());
        verify(repository, never()).save(any());
    }

    @Test
    void recusaTransicaoIncompativelComEstadoCom409() {
        Orcamento aprovado = Orcamento.criar("Revisão", itens());
        aprovado.aprovar();
        when(repository.findByUuidForUpdate(aprovado.getUuid())).thenReturn(Optional.of(aprovado));

        DomainException exception = assertThrows(DomainException.class,
                () -> service.reprovar(aprovado.getUuid(), null));

        assertEquals(409, exception.getStatus());
        verify(repository, never()).save(any());
    }

    @Test
    void recusaAprovarOrcamentoExpiradoOuCancelado() {
        Orcamento expirado = Orcamento.criar("Revisão", itens(), UUID.randomUUID());
        expirado.expirar(expirado.getExpiraEm());
        when(repository.findByUuidForUpdate(expirado.getUuid())).thenReturn(Optional.of(expirado));

        assertEquals(409, assertThrows(DomainException.class, () -> service.aprovar(expirado.getUuid())).getStatus());
    }

    private List<ItemOrcamento> itens() {
        return List.of(new ItemOrcamento(
                "Mão de obra", new Quantidade(2), Dinheiro.de(new BigDecimal("12.50"))));
    }
}
