package com.fiap.mekano.billing.infrastructure.repository;

import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
import com.fiap.mekano.billing.infrastructure.entity.PagamentoEntity;
import com.fiap.mekano.billing.infrastructure.mapper.PagamentoEntityMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PagamentoRepositoryAdapter implements PagamentoRepositoryPort {

    private final EntityManager entityManager;
    private final PagamentoEntityMapper mapper;

    @Inject
    public PagamentoRepositoryAdapter(EntityManager entityManager, PagamentoEntityMapper mapper) {
        this.entityManager = entityManager;
        this.mapper = mapper;
    }

    @Override
    public Pagamento save(Pagamento pagamento) {
        PagamentoEntity entity = entityManager.createQuery(
                        "select p from PagamentoEntity p where p.uuid = :uuid", PagamentoEntity.class)
                .setParameter("uuid", pagamento.getUuid())
                .getResultStream()
                .findFirst()
                .orElse(null);
        if (entity == null) {
            entityManager.persist(mapper.toEntity(pagamento));
        } else {
            entity.status = pagamento.getStatus().name();
            entity.referenciaExterna = pagamento.getReferenciaExterna();
            entity.confirmadoEm = pagamento.getConfirmadoEm();
        }
        return pagamento;
    }

    @Override
    public Optional<Pagamento> findByUuid(UUID uuid) {
        return entityManager.createQuery(
                        "select p from PagamentoEntity p where p.uuid = :uuid", PagamentoEntity.class)
                .setParameter("uuid", uuid)
                .getResultStream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public Optional<Pagamento> findByUuidForUpdate(UUID uuid) {
        return entityManager.createQuery(
                        "select p from PagamentoEntity p where p.uuid = :uuid", PagamentoEntity.class)
                .setParameter("uuid", uuid)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public Optional<Pagamento> findByOrcamentoUuid(UUID orcamentoUuid) {
        return entityManager.createQuery(
                        "select p from PagamentoEntity p where p.orcamentoUuid = :uuid", PagamentoEntity.class)
                .setParameter("uuid", orcamentoUuid)
                .getResultStream()
                .findFirst()
                .map(mapper::toDomain);
    }
}
