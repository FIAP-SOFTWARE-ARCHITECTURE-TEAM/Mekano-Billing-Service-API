package com.fiap.mekano.billing.rest.api.dto;

import com.fiap.mekano.billing.domain.model.Orcamento;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record OrcamentoResponse(
        UUID uuid,
        UUID ordemServicoUuid,
        String descricao,
        List<ItemOrcamentoResponse> itens,
        BigDecimal valorTotal,
        String status,
        LocalDateTime criadoEm,
        LocalDateTime expiraEm
) {
    public static OrcamentoResponse from(Orcamento orcamento) {
        List<ItemOrcamentoResponse> itens = orcamento.getItens().stream()
                .map(item -> new ItemOrcamentoResponse(
                        item.descricao(),
                        item.quantidade().valor(),
                        item.valorUnitario().valor(),
                        item.calcularSubtotal().valor()))
                .toList();
        return new OrcamentoResponse(
                orcamento.getUuid(),
                orcamento.getOrdemServicoUuid(),
                orcamento.getDescricao(),
                itens,
                orcamento.getValorTotal().valor(),
                orcamento.getStatus().name(),
                orcamento.getCriadoEm(),
                orcamento.getExpiraEm());
    }
}
