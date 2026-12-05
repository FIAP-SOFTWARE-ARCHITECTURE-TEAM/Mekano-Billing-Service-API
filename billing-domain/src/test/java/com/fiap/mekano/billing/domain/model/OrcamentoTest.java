package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Orçamento")
class OrcamentoTest {

    @Test
    @DisplayName("cria orçamento com total calculado e snapshot imutável dos itens")
    void deveCriarOrcamentoComSnapshotEValorTotal() {
        List<ItemOrcamento> itens = new ArrayList<>(List.of(
                item("Óleo", 2, "50.00"),
                item("Filtro", 1, "30.00")
        ));

        Orcamento orcamento = Orcamento.criar(" Manutenção preventiva ", itens, UUID.randomUUID());
        itens.clear();

        assertEquals("Manutenção preventiva", orcamento.getDescricao());
        assertEquals(new BigDecimal("130.00"), orcamento.getValorTotal().valor());
        assertEquals(2, orcamento.getItens().size());
        assertEquals(StatusOrcamento.PENDENTE, orcamento.getStatus());
        assertEquals(orcamento.getCriadoEm().plusHours(72), orcamento.getExpiraEm());
        assertTrue(orcamento.estaVencido(orcamento.getExpiraEm().plusNanos(1)));
        assertThrows(UnsupportedOperationException.class, () -> orcamento.getItens().clear());
    }

    @Test
    @DisplayName("orçamento sem referência de OS não recebe prazo de expiração")
    void naoDefineExpiracaoSemReferenciaDeOs() {
        Orcamento orcamento = Orcamento.criar("Reparo", List.of(item("Serviço", 1, "75.00")));

        assertNull(orcamento.getOrdemServicoUuid());
        assertNull(orcamento.getExpiraEm());
        assertFalse(orcamento.estaVencido(LocalDateTime.now().plusDays(100)));
        assertThrows(DomainException.class, () -> orcamento.expirar(LocalDateTime.MAX));
        assertEquals(StatusOrcamento.PENDENTE, orcamento.getStatus());
    }

    @Test
    @DisplayName("só expira no instante do vencimento ou depois")
    void expiraSomenteNoVencimentoOuDepois() {
        LocalDateTime expiraEm = LocalDateTime.of(2026, 12, 1, 12, 0);
        Orcamento orcamento = orcamentoComExpiracao(expiraEm);

        assertFalse(orcamento.estaVencido(expiraEm.minusNanos(1)));
        assertThrows(DomainException.class, () -> orcamento.expirar(expiraEm.minusNanos(1)));
        assertEquals(StatusOrcamento.PENDENTE, orcamento.getStatus());

        assertTrue(orcamento.estaVencido(expiraEm));
        orcamento.expirar(expiraEm);
        assertEquals(StatusOrcamento.EXPIRADO, orcamento.getStatus());
    }

    @Test
    @DisplayName("aprovação repetida é idempotente e não envolve autorização")
    void aprovarDuasVezesMantemEstadoAprovado() {
        Orcamento orcamento = novoOrcamento();

        orcamento.aprovar();
        orcamento.aprovar();

        assertEquals(StatusOrcamento.APROVADO, orcamento.getStatus());
    }

    @Test
    @DisplayName("reprovação repetida é idempotente")
    void reprovarDuasVezesMantemEstadoReprovado() {
        Orcamento orcamento = novoOrcamento();

        orcamento.reprovar();
        orcamento.reprovar();

        assertEquals(StatusOrcamento.REPROVADO, orcamento.getStatus());
    }

    @Test
    @DisplayName("transições conflitantes e orçamento sem itens são rejeitados")
    void rejeitaTransicoesConflitantesEItensInvalidos() {
        Orcamento aprovado = novoOrcamento();
        aprovado.aprovar();
        assertThrows(DomainException.class, aprovado::reprovar);
        assertThrows(DomainException.class, () -> aprovado.expirar(LocalDateTime.MAX));

        Orcamento expirado = orcamentoComExpiracao(LocalDateTime.of(2026, 12, 1, 12, 0));
        expirado.expirar(expirado.getExpiraEm());
        assertThrows(DomainException.class, expirado::aprovar);

        assertThrows(DomainException.class, () -> Orcamento.criar("Sem itens", List.of()));
        assertThrows(DomainException.class, () -> Orcamento.criar(" ", List.of(item("Serviço", 1, "1.00"))));
        assertThrows(DomainException.class, () -> Orcamento.criar("Item nulo", java.util.Arrays.asList((ItemOrcamento) null)));
        assertThrows(DomainException.class, () -> new ItemOrcamento(
                " ", new Quantidade(1), Dinheiro.de(BigDecimal.ONE)));
        assertThrows(DomainException.class, () -> Orcamento.criar("Total excedido", List.of(
                item("Limite", 1, "99999999999999999.99"),
                item("Excedente", 1, "0.01")
        )));
        assertThrows(DomainException.class, () -> Orcamento.reconstituir(
                UUID.randomUUID(),
                null,
                "Total inconsistente",
                List.of(item("Serviço", 1, "1.00")),
                Dinheiro.de(new BigDecimal("2.00")),
                StatusOrcamento.PENDENTE,
                LocalDateTime.now(),
                null
        ));
    }

    private Orcamento novoOrcamento() {
        return Orcamento.criar("Orçamento", List.of(item("Serviço", 1, "100.00")));
    }

    private Orcamento orcamentoComExpiracao(LocalDateTime expiraEm) {
        return Orcamento.reconstituir(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Orçamento",
                List.of(item("Serviço", 1, "100.00")),
                Dinheiro.de(new BigDecimal("100.00")),
                StatusOrcamento.PENDENTE,
                expiraEm.minusHours(72),
                expiraEm
        );
    }

    private ItemOrcamento item(String descricao, long quantidade, String valor) {
        return new ItemOrcamento(
                descricao,
                new Quantidade(quantidade),
                Dinheiro.de(new BigDecimal(valor))
        );
    }
}
