package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class Orcamento {

    private static final long PRAZO_EXPIRACAO_HORAS = 72;

    private final UUID uuid;
    private final UUID ordemServicoUuid;
    private final String descricao;
    private final List<ItemOrcamento> itens;
    private final Dinheiro valorTotal;
    private final LocalDateTime criadoEm;
    private final LocalDateTime expiraEm;
    private StatusOrcamento status;

    private Orcamento(UUID uuid, UUID ordemServicoUuid, String descricao, List<ItemOrcamento> itens,
                      Dinheiro valorTotal, StatusOrcamento status, LocalDateTime criadoEm,
                      LocalDateTime expiraEm) {
        if (uuid == null) {
            throw new DomainException("uuid do orçamento não pode ser nulo");
        }
        this.uuid = uuid;
        this.ordemServicoUuid = ordemServicoUuid;
        this.descricao = validarDescricao(descricao);
        this.itens = validarItens(itens);
        if (valorTotal == null || status == null || criadoEm == null) {
            throw new DomainException("valor total, status e data de criação são obrigatórios");
        }
        this.valorTotal = valorTotal;
        this.status = status;
        this.criadoEm = criadoEm;
        this.expiraEm = expiraEm;

        Dinheiro totalCalculado = calcularValorTotal(this.itens);
        if (this.valorTotal.valor().compareTo(totalCalculado.valor()) != 0) {
            throw new DomainException("valor total do orçamento não corresponde à soma dos itens");
        }
        if ((ordemServicoUuid == null) != (expiraEm == null)) {
            throw new DomainException("prazo de expiração deve existir somente para orçamento vinculado a OS");
        }
    }

    public static Orcamento criar(String descricao, List<ItemOrcamento> itens) {
        return criar(descricao, itens, null);
    }

    public static Orcamento criar(String descricao, List<ItemOrcamento> itens, UUID ordemServicoUuid) {
        LocalDateTime agora = LocalDateTime.now();
        List<ItemOrcamento> itensValidos = validarItens(itens);
        return new Orcamento(
                UUID.randomUUID(),
                ordemServicoUuid,
                descricao,
                itensValidos,
                calcularValorTotal(itensValidos),
                StatusOrcamento.PENDENTE,
                agora,
                ordemServicoUuid == null ? null : agora.plusHours(PRAZO_EXPIRACAO_HORAS)
        );
    }

    public static Orcamento reconstituir(UUID uuid, UUID ordemServicoUuid, String descricao,
                                         List<ItemOrcamento> itens, Dinheiro valorTotal,
                                         StatusOrcamento status, LocalDateTime criadoEm,
                                         LocalDateTime expiraEm) {
        return new Orcamento(uuid, ordemServicoUuid, descricao, itens, valorTotal, status, criadoEm, expiraEm);
    }

    public void aprovar() {
        if (status == StatusOrcamento.APROVADO) {
            return;
        }
        exigirPendente("aprovar");
        status = StatusOrcamento.APROVADO;
    }

    public void reprovar() {
        if (status == StatusOrcamento.REPROVADO) {
            return;
        }
        exigirPendente("reprovar");
        status = StatusOrcamento.REPROVADO;
    }

    public void expirar(LocalDateTime instante) {
        exigirPendente("expirar");
        if (!estaVencido(instante)) {
            throw new DomainException("não é possível expirar orçamento antes do prazo");
        }
        status = StatusOrcamento.EXPIRADO;
    }

    public boolean estaVencido(LocalDateTime instante) {
        Objects.requireNonNull(instante, "instante não pode ser nulo");
        return status == StatusOrcamento.PENDENTE && expiraEm != null && !instante.isBefore(expiraEm);
    }

    private void exigirPendente(String operacao) {
        if (status != StatusOrcamento.PENDENTE) {
            throw new DomainException("não é possível " + operacao + " orçamento com status " + status);
        }
    }

    private static String validarDescricao(String descricao) {
        if (descricao == null || descricao.isBlank()) {
            throw new DomainException("descrição do orçamento é obrigatória");
        }
        return descricao.strip();
    }

    private static List<ItemOrcamento> validarItens(List<ItemOrcamento> itens) {
        if (itens == null || itens.isEmpty()) {
            throw new DomainException("orçamento deve possuir ao menos um item");
        }
        if (itens.stream().anyMatch(Objects::isNull)) {
            throw new DomainException("orçamento não pode conter item nulo");
        }
        return List.copyOf(itens);
    }

    private static Dinheiro calcularValorTotal(List<ItemOrcamento> itens) {
        return itens.stream()
                .map(ItemOrcamento::calcularSubtotal)
                .reduce(Dinheiro.zero(), Dinheiro::somar);
    }

    public UUID getUuid() {
        return uuid;
    }

    public UUID getOrdemServicoUuid() {
        return ordemServicoUuid;
    }

    public String getDescricao() {
        return descricao;
    }

    public List<ItemOrcamento> getItens() {
        return itens;
    }

    public Dinheiro getValorTotal() {
        return valorTotal;
    }

    public StatusOrcamento getStatus() {
        return status;
    }

    public LocalDateTime getCriadoEm() {
        return criadoEm;
    }

    public LocalDateTime getExpiraEm() {
        return expiraEm;
    }
}
