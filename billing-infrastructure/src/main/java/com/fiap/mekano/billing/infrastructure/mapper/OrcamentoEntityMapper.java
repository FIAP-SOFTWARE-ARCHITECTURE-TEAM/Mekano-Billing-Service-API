package com.fiap.mekano.billing.infrastructure.mapper;

import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import com.fiap.mekano.billing.infrastructure.entity.ItemOrcamentoEntity;
import com.fiap.mekano.billing.infrastructure.entity.OrcamentoEntity;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class OrcamentoEntityMapper {

    public OrcamentoEntity toEntity(Orcamento orcamento) {
        OrcamentoEntity entity = new OrcamentoEntity();
        entity.uuid = orcamento.getUuid();
        entity.ordemServicoUuid = orcamento.getOrdemServicoUuid();
        entity.descricao = orcamento.getDescricao();
        entity.valorTotal = orcamento.getValorTotal().valor();
        entity.status = orcamento.getStatus().name();
        entity.criadoEm = orcamento.getCriadoEm();
        entity.expiraEm = orcamento.getExpiraEm();
        return entity;
    }

    public List<ItemOrcamentoEntity> toItemEntities(Orcamento orcamento, Long orcamentoId) {
        return orcamento.getItens().stream().map(item -> {
            ItemOrcamentoEntity entity = new ItemOrcamentoEntity();
            entity.uuid = UUID.randomUUID();
            entity.orcamentoId = orcamentoId;
            entity.descricao = item.descricao();
            entity.quantidade = item.quantidade().valor();
            entity.valorUnitario = item.valorUnitario().valor();
            return entity;
        }).toList();
    }

    public Orcamento toDomain(OrcamentoEntity entity, List<ItemOrcamentoEntity> itemEntities) {
        List<ItemOrcamento> itens = itemEntities.stream()
                .map(item -> new ItemOrcamento(
                        item.descricao,
                        new Quantidade(item.quantidade),
                        new Dinheiro(item.valorUnitario)))
                .toList();
        return Orcamento.reconstituir(
                entity.uuid,
                entity.ordemServicoUuid,
                entity.descricao,
                itens,
                new Dinheiro(entity.valorTotal),
                StatusOrcamento.valueOf(entity.status),
                entity.criadoEm,
                entity.expiraEm);
    }
}
