package com.fiap.mekano.billing.infrastructure.mapper;

import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.infrastructure.entity.PagamentoEntity;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class PagamentoEntityMapper {

    public PagamentoEntity toEntity(Pagamento pagamento) {
        PagamentoEntity entity = new PagamentoEntity();
        entity.uuid = pagamento.getUuid();
        entity.orcamentoUuid = pagamento.getOrcamentoUuid();
        entity.valor = pagamento.getValor().valor();
        entity.status = pagamento.getStatus().name();
        entity.referenciaExterna = pagamento.getReferenciaExterna();
        entity.criadoEm = pagamento.getCriadoEm();
        entity.confirmadoEm = pagamento.getConfirmadoEm();
        return entity;
    }

    public Pagamento toDomain(PagamentoEntity entity) {
        return Pagamento.reconstituir(
                entity.uuid,
                entity.orcamentoUuid,
                new Dinheiro(entity.valor),
                StatusPagamento.valueOf(entity.status),
                entity.referenciaExterna,
                entity.criadoEm,
                entity.confirmadoEm);
    }
}
