package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.exception.EstadoInvalidoException;
import com.fiap.mekano.billing.domain.exception.ValidacaoException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class Orcamento {

    /** Prazo de aprovação: 72 h contadas da emissão (RN-017, RN-059). */
    public static final Duration PRAZO_APROVACAO = Duration.ofHours(72);
    private static final int TAMANHO_MAXIMO_MOTIVO = 255;

    private final UUID uuid;
    private final UUID ordemServicoUuid;
    private final UUID clienteUuid;
    private final TipoOrcamento tipo;
    private final UUID orcamentoOrigemUuid;
    private final String descricao;
    private final List<ItemOrcamento> itens;
    private final Dinheiro valorTotal;
    private final LocalDateTime criadoEm;
    private LocalDateTime expiraEm;
    private StatusOrcamento status;
    private UUID substituidoPorUuid;
    private String motivoReprovacao;

    private Orcamento(UUID uuid, UUID ordemServicoUuid, UUID clienteUuid, TipoOrcamento tipo,
                      UUID orcamentoOrigemUuid, String descricao, List<ItemOrcamento> itens,
                      Dinheiro valorTotal, StatusOrcamento status, LocalDateTime criadoEm,
                      LocalDateTime expiraEm, UUID substituidoPorUuid, String motivoReprovacao) {
        if (uuid == null) {
            throw new ValidacaoException("uuid do orçamento não pode ser nulo");
        }
        this.uuid = uuid;
        this.ordemServicoUuid = ordemServicoUuid;
        this.clienteUuid = clienteUuid;
        this.tipo = tipo == null ? TipoOrcamento.INICIAL : tipo;
        this.orcamentoOrigemUuid = orcamentoOrigemUuid;
        this.descricao = validarDescricao(descricao);
        this.itens = validarItens(itens);
        if (valorTotal == null || status == null || criadoEm == null) {
            throw new ValidacaoException("valor total, status e data de criação são obrigatórios");
        }
        this.valorTotal = valorTotal;
        this.status = status;
        this.criadoEm = criadoEm;
        this.expiraEm = expiraEm;
        this.substituidoPorUuid = substituidoPorUuid;
        this.motivoReprovacao = normalizarMotivo(motivoReprovacao);

        Dinheiro totalCalculado = calcularValorTotal(this.itens);
        if (this.valorTotal.valor().compareTo(totalCalculado.valor()) != 0) {
            throw new ValidacaoException("valor total do orçamento não corresponde à soma dos itens");
        }
        if ((ordemServicoUuid == null) != (expiraEm == null)) {
            throw new ValidacaoException("prazo de expiração deve existir somente para orçamento vinculado a OS");
        }
        if ((this.tipo == TipoOrcamento.ADENDO) != (orcamentoOrigemUuid != null)) {
            throw new ValidacaoException("adendo exige orçamento de origem e o orçamento inicial não o possui");
        }
        if (this.tipo == TipoOrcamento.ADENDO && ordemServicoUuid == null) {
            throw new ValidacaoException("adendo deve estar vinculado a uma OS");
        }
        if ((status == StatusOrcamento.CANCELADO) != (substituidoPorUuid != null)) {
            throw new ValidacaoException("orçamento cancelado exige o orçamento que o substituiu");
        }
    }

    public static Orcamento criar(String descricao, List<ItemOrcamento> itens) {
        return criar(descricao, itens, null);
    }

    public static Orcamento criar(String descricao, List<ItemOrcamento> itens, UUID ordemServicoUuid) {
        return criarInicial(descricao, itens, ordemServicoUuid, null, agoraUtc());
    }

    /** Orçamento inicial gerado a partir do diagnóstico (RN-016) ou criado manualmente. */
    public static Orcamento criarInicial(String descricao, List<ItemOrcamento> itens, UUID ordemServicoUuid,
                                         UUID clienteUuid, LocalDateTime agora) {
        List<ItemOrcamento> itensValidos = validarItens(itens);
        return new Orcamento(
                UUID.randomUUID(), ordemServicoUuid, clienteUuid, TipoOrcamento.INICIAL, null,
                descricao, itensValidos, calcularValorTotal(itensValidos), StatusOrcamento.PENDENTE,
                agora, ordemServicoUuid == null ? null : agora.plus(PRAZO_APROVACAO), null, null);
    }

    /**
     * Emite o adendo a pedido do mecânico (RN-020, RN-059): só itens novos, prazo de 72 h contadas da
     * emissão, valor total igual à soma dos itens do adendo.
     */
    public static Orcamento emitirAdendo(Orcamento origem, String descricao, List<ItemOrcamento> itens,
                                         LocalDateTime agora) {
        Objects.requireNonNull(origem, "orçamento de origem não pode ser nulo");
        if (origem.tipo != TipoOrcamento.INICIAL || origem.status != StatusOrcamento.APROVADO) {
            // ERR-057
            throw new EstadoInvalidoException("adendo exige orçamento original aprovado");
        }
        List<ItemOrcamento> itensValidos = validarItens(itens);
        return new Orcamento(
                UUID.randomUUID(), origem.ordemServicoUuid, origem.clienteUuid, TipoOrcamento.ADENDO,
                origem.uuid, descricao, itensValidos, calcularValorTotal(itensValidos),
                StatusOrcamento.PENDENTE, agora, agora.plus(PRAZO_APROVACAO), null, null);
    }

    public static Orcamento reconstituir(UUID uuid, UUID ordemServicoUuid, UUID clienteUuid, TipoOrcamento tipo,
                                         UUID orcamentoOrigemUuid, String descricao,
                                         List<ItemOrcamento> itens, Dinheiro valorTotal,
                                         StatusOrcamento status, LocalDateTime criadoEm,
                                         LocalDateTime expiraEm, UUID substituidoPorUuid,
                                         String motivoReprovacao) {
        return new Orcamento(uuid, ordemServicoUuid, clienteUuid, tipo, orcamentoOrigemUuid, descricao, itens,
                valorTotal, status, criadoEm, expiraEm, substituidoPorUuid, motivoReprovacao);
    }

    public static Orcamento reconstituir(UUID uuid, UUID ordemServicoUuid, String descricao,
                                         List<ItemOrcamento> itens, Dinheiro valorTotal,
                                         StatusOrcamento status, LocalDateTime criadoEm,
                                         LocalDateTime expiraEm) {
        return new Orcamento(uuid, ordemServicoUuid, null, TipoOrcamento.INICIAL, null, descricao, itens,
                valorTotal, status, criadoEm, expiraEm, null, null);
    }

    public void aprovar() {
        if (status == StatusOrcamento.APROVADO) {
            return;
        }
        exigirPendente("aprovar");
        status = StatusOrcamento.APROVADO;
    }

    public void reprovar() {
        reprovar(null);
    }

    public void reprovar(String motivo) {
        if (status == StatusOrcamento.REPROVADO) {
            return;
        }
        exigirPendente("reprovar");
        this.motivoReprovacao = normalizarMotivo(motivo);
        status = StatusOrcamento.REPROVADO;
    }

    public void expirar(LocalDateTime instante) {
        exigirPendente("expirar");
        if (!estaVencido(instante)) {
            throw new EstadoInvalidoException("não é possível expirar orçamento antes do prazo");
        }
        status = StatusOrcamento.EXPIRADO;
    }

    /**
     * Recusa de reserva no orçamento inicial (RN-043): cancela o aprovado e devolve o novo orçamento
     * PENDENTE com os mesmos itens e o prazo de 72 h recomeçando.
     */
    public Orcamento cancelarESubstituir(LocalDateTime agora) {
        if (tipo != TipoOrcamento.INICIAL || status != StatusOrcamento.APROVADO) {
            throw new EstadoInvalidoException("só o orçamento inicial aprovado pode ser refeito");
        }
        Orcamento novo = criarInicial(descricao, itens, ordemServicoUuid, clienteUuid, agora);
        this.substituidoPorUuid = novo.uuid;
        this.status = StatusOrcamento.CANCELADO;
        return novo;
    }

    /** Recusa de reserva no adendo (RN-043, RN-059): volta a PENDENTE e o prazo de 72 h recomeça. */
    public void devolverAPendente(LocalDateTime agora) {
        if (tipo != TipoOrcamento.ADENDO || status != StatusOrcamento.APROVADO) {
            throw new EstadoInvalidoException("só o adendo aprovado pode voltar a pendente");
        }
        this.status = StatusOrcamento.PENDENTE;
        this.expiraEm = agora.plus(PRAZO_APROVACAO);
    }

    public boolean estaVencido(LocalDateTime instante) {
        Objects.requireNonNull(instante, "instante não pode ser nulo");
        return status == StatusOrcamento.PENDENTE && expiraEm != null && !instante.isBefore(expiraEm);
    }

    public boolean ehAdendo() {
        return tipo == TipoOrcamento.ADENDO;
    }

    private void exigirPendente(String operacao) {
        if (status != StatusOrcamento.PENDENTE) {
            // ERR-056: ação recusada por estado do recurso é 409 (ADR-004).
            throw new EstadoInvalidoException("não é possível " + operacao + " orçamento com status " + status);
        }
    }

    private static LocalDateTime agoraUtc() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    private static String normalizarMotivo(String motivo) {
        if (motivo == null || motivo.isBlank()) {
            return null;
        }
        String valor = motivo.strip();
        if (valor.length() > TAMANHO_MAXIMO_MOTIVO) {
            throw new ValidacaoException("motivo da reprovação deve ter no máximo 255 caracteres");
        }
        return valor;
    }

    private static String validarDescricao(String descricao) {
        if (descricao == null || descricao.isBlank()) {
            throw new ValidacaoException("descrição do orçamento é obrigatória");
        }
        return descricao.strip();
    }

    private static List<ItemOrcamento> validarItens(List<ItemOrcamento> itens) {
        if (itens == null || itens.isEmpty()) {
            throw new ValidacaoException("orçamento deve possuir ao menos um item");
        }
        if (itens.stream().anyMatch(Objects::isNull)) {
            throw new ValidacaoException("orçamento não pode conter item nulo");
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

    public UUID getClienteUuid() {
        return clienteUuid;
    }

    public TipoOrcamento getTipo() {
        return tipo;
    }

    public UUID getOrcamentoOrigemUuid() {
        return orcamentoOrigemUuid;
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

    public UUID getSubstituidoPorUuid() {
        return substituidoPorUuid;
    }

    public String getMotivoReprovacao() {
        return motivoReprovacao;
    }
}
