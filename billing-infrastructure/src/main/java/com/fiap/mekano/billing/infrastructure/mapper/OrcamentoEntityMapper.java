package com.fiap.mekano.billing.infrastructure.mapper;

import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.TipoItem;
import com.fiap.mekano.billing.domain.model.TipoOrcamento;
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
        entity.clienteUuid = orcamento.getClienteUuid();
        entity.tipo = orcamento.getTipo().name();
        entity.orcamentoOrigemUuid = orcamento.getOrcamentoOrigemUuid();
        entity.descricao = orcamento.getDescricao();
        entity.valorTotal = orcamento.getValorTotal().valor();
        criadoEAtualizaveis(entity, orcamento);
        entity.criadoEm = orcamento.getCriadoEm();
        return entity;
    }

    /** Campos que mudam depois da criação: status, prazo, orçamento substituto e motivo da reprovação. */
    public void atualizarEntity(OrcamentoEntity entity, Orcamento orcamento) {
        criadoEAtualizaveis(entity, orcamento);
    }

    private void criadoEAtualizaveis(OrcamentoEntity entity, Orcamento orcamento) {
        entity.status = orcamento.getStatus().name();
        entity.expiraEm = orcamento.getExpiraEm();
        entity.substituidoPorUuid = orcamento.getSubstituidoPorUuid();
        entity.motivoReprovacao = orcamento.getMotivoReprovacao();
    }

    public List<ItemOrcamentoEntity> toItemEntities(Orcamento orcamento, Long orcamentoId) {
        return orcamento.getItens().stream().map(item -> {
            ItemOrcamentoEntity entity = new ItemOrcamentoEntity();
            entity.uuid = UUID.randomUUID();
            entity.orcamentoId = orcamentoId;
            entity.descricao = item.descricao();
            entity.quantidade = item.quantidade().valor();
            entity.valorUnitario = item.valorUnitario().valor();
            entity.tipo = item.tipo() == null ? null : item.tipo().name();
            entity.referenciaUuid = item.referenciaUuid();
            return entity;
        }).toList();
    }

    public Orcamento toDomain(OrcamentoEntity entity, List<ItemOrcamentoEntity> itemEntities) {
        List<ItemOrcamento> itens = itemEntities.stream()
                .map(item -> new ItemOrcamento(
                        item.descricao,
                        new Quantidade(item.quantidade),
                        new Dinheiro(item.valorUnitario),
                        item.tipo == null ? null : TipoItem.valueOf(item.tipo),
                        item.referenciaUuid))
                .toList();
        return Orcamento.reconstituir(
                entity.uuid,
                entity.ordemServicoUuid,
                entity.clienteUuid,
                TipoOrcamento.valueOf(entity.tipo),
                entity.orcamentoOrigemUuid,
                entity.descricao,
                itens,
                new Dinheiro(entity.valorTotal),
                StatusOrcamento.valueOf(entity.status),
                entity.criadoEm,
                entity.expiraEm,
                entity.substituidoPorUuid,
                entity.motivoReprovacao);
    }
}
