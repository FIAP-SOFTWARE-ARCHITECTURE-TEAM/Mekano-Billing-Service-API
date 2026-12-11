package com.fiap.mekano.billing.infrastructure.repository;

import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.infrastructure.entity.ItemOrcamentoEntity;
import com.fiap.mekano.billing.infrastructure.entity.OrcamentoEntity;
import com.fiap.mekano.billing.infrastructure.mapper.OrcamentoEntityMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class OrcamentoRepositoryAdapter implements OrcamentoRepositoryPort {

    private final EntityManager entityManager;
    private final OrcamentoEntityMapper mapper;

    @Inject
    public OrcamentoRepositoryAdapter(EntityManager entityManager, OrcamentoEntityMapper mapper) {
        this.entityManager = entityManager;
        this.mapper = mapper;
    }

    @Override
    public Orcamento save(Orcamento orcamento) {
        OrcamentoEntity entity = entityManager.createQuery(
                        "select o from OrcamentoEntity o where o.uuid = :uuid", OrcamentoEntity.class)
                .setParameter("uuid", orcamento.getUuid())
                .getResultStream()
                .findFirst()
                .orElse(null);
        if (entity == null) {
            entity = mapper.toEntity(orcamento);
            entityManager.persist(entity);
            entityManager.flush();
            for (ItemOrcamentoEntity item : mapper.toItemEntities(orcamento, entity.id)) {
                entityManager.persist(item);
            }
        } else {
            entity.status = orcamento.getStatus().name();
        }
        return mapper.toDomain(entity, listarItens(entity.id));
    }

    @Override
    public Optional<Orcamento> findByUuid(UUID uuid) {
        return entityManager.createQuery(
                        "select o from OrcamentoEntity o where o.uuid = :uuid", OrcamentoEntity.class)
                .setParameter("uuid", uuid)
                .getResultStream()
                .findFirst()
                .map(entity -> mapper.toDomain(entity, listarItens(entity.id)));
    }

    @Override
    public Optional<Orcamento> findByUuidForUpdate(UUID uuid) {
        return entityManager.createQuery(
                        "select o from OrcamentoEntity o where o.uuid = :uuid", OrcamentoEntity.class)
                .setParameter("uuid", uuid)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst()
                .map(entity -> mapper.toDomain(entity, listarItens(entity.id)));
    }

    @Override
    public List<Orcamento> findByOrdemServicoUuid(UUID ordemServicoUuid) {
        return entityManager.createQuery(
                        "select o from OrcamentoEntity o where o.ordemServicoUuid = :ordemServicoUuid "
                                + "order by o.criadoEm desc", OrcamentoEntity.class)
                .setParameter("ordemServicoUuid", ordemServicoUuid)
                .getResultStream()
                .map(entity -> mapper.toDomain(entity, listarItens(entity.id)))
                .toList();
    }

    private List<ItemOrcamentoEntity> listarItens(Long orcamentoId) {
        return entityManager.createQuery(
                        "select i from ItemOrcamentoEntity i where i.orcamentoId = :orcamentoId order by i.id",
                        ItemOrcamentoEntity.class)
                .setParameter("orcamentoId", orcamentoId)
                .getResultList();
    }
}
