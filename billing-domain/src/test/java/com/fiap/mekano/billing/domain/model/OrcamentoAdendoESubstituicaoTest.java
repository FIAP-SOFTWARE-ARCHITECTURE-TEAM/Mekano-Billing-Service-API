package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrcamentoAdendoESubstituicaoTest {

    private static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 20, 12, 0);
    private static final UUID OS = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();

    @Test
    @DisplayName("orçamento inicial nasce pendente com prazo de 72 h da emissão")
    void inicialTemPrazoDe72Horas() {
        Orcamento orcamento = inicial();

        assertEquals(TipoOrcamento.INICIAL, orcamento.getTipo());
        assertEquals(StatusOrcamento.PENDENTE, orcamento.getStatus());
        assertEquals(AGORA.plusHours(72), orcamento.getExpiraEm());
        assertEquals(CLIENTE, orcamento.getClienteUuid());
        assertFalse(orcamento.ehAdendo());
    }

    @Test
    @DisplayName("adendo só com itens novos, prazo de 72 h da emissão e valor próprio (RN-020, RN-059)")
    void adendoSoComItensNovos() {
        Orcamento origem = inicial();
        origem.aprovar();
        LocalDateTime emissao = AGORA.plusHours(10);

        Orcamento adendo = Orcamento.emitirAdendo(origem, "Adendo", List.of(item("Disco", 1, "150.00")), emissao);

        assertTrue(adendo.ehAdendo());
        assertEquals(origem.getUuid(), adendo.getOrcamentoOrigemUuid());
        assertEquals(OS, adendo.getOrdemServicoUuid());
        assertEquals(CLIENTE, adendo.getClienteUuid());
        assertEquals(new BigDecimal("150.00"), adendo.getValorTotal().valor());
        assertEquals(emissao.plusHours(72), adendo.getExpiraEm());
        assertEquals(StatusOrcamento.PENDENTE, adendo.getStatus());
    }

    @Test
    @DisplayName("adendo exige orçamento original inicial e aprovado (ERR-057)")
    void adendoExigeOriginalAprovado() {
        Orcamento pendente = inicial();
        DomainException naoAprovado = assertThrows(DomainException.class,
                () -> Orcamento.emitirAdendo(pendente, "Adendo", List.of(item("Disco", 1, "1.00")), AGORA));
        assertEquals(409, naoAprovado.getStatus());

        pendente.aprovar();
        Orcamento adendo = Orcamento.emitirAdendo(pendente, "Adendo", List.of(item("Disco", 1, "1.00")), AGORA);
        adendo.aprovar();
        assertThrows(DomainException.class,
                () -> Orcamento.emitirAdendo(adendo, "Adendo do adendo", List.of(item("X", 1, "1.00")), AGORA));
    }

    @Test
    @DisplayName("valor unitário zero é recusado com 400 (RN-021, ERR-005)")
    void valorUnitarioZeroEhRecusado() {
        DomainException exception = assertThrows(DomainException.class, () -> item("Brinde", 1, "0.00"));
        assertEquals(400, exception.getStatus());
    }

    @Test
    @DisplayName("reprovação guarda o motivo opcional e limita a 255 caracteres (RN-019)")
    void reprovacaoComMotivo() {
        Orcamento comMotivo = inicial();
        comMotivo.reprovar("  Muito caro ");
        assertEquals("Muito caro", comMotivo.getMotivoReprovacao());
        assertEquals(StatusOrcamento.REPROVADO, comMotivo.getStatus());

        Orcamento semMotivo = inicial();
        semMotivo.reprovar("   ");
        assertNull(semMotivo.getMotivoReprovacao());

        Orcamento longo = inicial();
        DomainException exception = assertThrows(DomainException.class, () -> longo.reprovar("x".repeat(256)));
        assertEquals(400, exception.getStatus());
    }

    @Test
    @DisplayName("recusa de reserva no inicial: cancela o aprovado e gera outro com 72 h recomeçando (RN-043)")
    void cancelarESubstituir() {
        Orcamento aprovado = inicial();
        aprovado.aprovar();
        LocalDateTime depois = AGORA.plusHours(30);

        Orcamento novo = aprovado.cancelarESubstituir(depois);

        assertEquals(StatusOrcamento.CANCELADO, aprovado.getStatus());
        assertEquals(novo.getUuid(), aprovado.getSubstituidoPorUuid());
        assertNotEquals(aprovado.getUuid(), novo.getUuid());
        assertEquals(StatusOrcamento.PENDENTE, novo.getStatus());
        assertEquals(depois.plusHours(72), novo.getExpiraEm());
        assertEquals(aprovado.getItens(), novo.getItens());
        assertEquals(CLIENTE, novo.getClienteUuid());
        assertThrows(DomainException.class, aprovado::aprovar);
        assertThrows(DomainException.class, aprovado::reprovar);
    }

    @Test
    @DisplayName("só o inicial aprovado pode ser refeito")
    void cancelarESubstituirExigeInicialAprovado() {
        Orcamento pendente = inicial();
        assertEquals(409, assertThrows(DomainException.class, () -> pendente.cancelarESubstituir(AGORA)).getStatus());

        pendente.aprovar();
        Orcamento adendo = Orcamento.emitirAdendo(pendente, "Adendo", List.of(item("X", 1, "1.00")), AGORA);
        adendo.aprovar();
        assertEquals(409, assertThrows(DomainException.class, () -> adendo.cancelarESubstituir(AGORA)).getStatus());
    }

    @Test
    @DisplayName("recusa de reserva no adendo: volta a pendente e o prazo recomeça (RN-043, RN-059)")
    void devolverAPendente() {
        Orcamento origem = inicial();
        origem.aprovar();
        Orcamento adendo = Orcamento.emitirAdendo(origem, "Adendo", List.of(item("X", 1, "1.00")), AGORA);
        adendo.aprovar();
        LocalDateTime volta = AGORA.plusHours(50);

        adendo.devolverAPendente(volta);

        assertEquals(StatusOrcamento.PENDENTE, adendo.getStatus());
        assertEquals(volta.plusHours(72), adendo.getExpiraEm());
        assertEquals(AGORA, adendo.getCriadoEm());
        assertEquals(409, assertThrows(DomainException.class, () -> origem.devolverAPendente(volta)).getStatus());
    }

    @Test
    @DisplayName("expira só após o prazo; adendo expirado também (RN-017, RN-059)")
    void expira() {
        Orcamento orcamento = inicial();
        assertThrows(DomainException.class, () -> orcamento.expirar(AGORA.plusHours(71)));
        assertFalse(orcamento.estaVencido(AGORA.plusHours(71)));
        assertTrue(orcamento.estaVencido(AGORA.plusHours(72)));

        orcamento.expirar(AGORA.plusHours(72));
        assertEquals(StatusOrcamento.EXPIRADO, orcamento.getStatus());
        assertEquals(409, assertThrows(DomainException.class, orcamento::aprovar).getStatus());
    }

    @Test
    @DisplayName("invariantes da reconstituição: adendo exige origem e cancelado exige substituto")
    void invariantes() {
        List<ItemOrcamento> itens = List.of(item("X", 1, "1.00"));
        Dinheiro total = Dinheiro.de(new BigDecimal("1.00"));
        assertThrows(DomainException.class, () -> Orcamento.reconstituir(UUID.randomUUID(), OS, CLIENTE,
                TipoOrcamento.ADENDO, null, "Adendo", itens, total, StatusOrcamento.PENDENTE, AGORA,
                AGORA.plusHours(72), null, null));
        assertThrows(DomainException.class, () -> Orcamento.reconstituir(UUID.randomUUID(), OS, CLIENTE,
                TipoOrcamento.INICIAL, null, "Cancelado", itens, total, StatusOrcamento.CANCELADO, AGORA,
                AGORA.plusHours(72), null, null));
        assertThrows(DomainException.class, () -> Orcamento.reconstituir(UUID.randomUUID(), null, CLIENTE,
                TipoOrcamento.ADENDO, UUID.randomUUID(), "Adendo sem OS", itens, total, StatusOrcamento.PENDENTE,
                AGORA, null, null, null));
    }

    private Orcamento inicial() {
        return Orcamento.criarInicial("Orçamento", List.of(item("Serviço", 1, "100.00")), OS, CLIENTE, AGORA);
    }

    private ItemOrcamento item(String descricao, long quantidade, String valor) {
        return new ItemOrcamento(descricao, new Quantidade(quantidade), Dinheiro.de(new BigDecimal(valor)));
    }
}
