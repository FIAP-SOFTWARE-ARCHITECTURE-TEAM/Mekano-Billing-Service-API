package com.fiap.mekano.billing.application.service.orcamento;

import com.fiap.mekano.billing.domain.model.ItemOrcamento;

import java.util.List;
import java.util.UUID;

public record CreateOrcamentoCommand(
        String descricao,
        List<ItemOrcamento> itens,
        UUID ordemServicoUuid
) {
}
