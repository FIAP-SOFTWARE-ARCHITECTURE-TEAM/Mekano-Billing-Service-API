package com.fiap.mekano.billing.infrastructure.repository;

import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import com.fiap.mekano.billing.infrastructure.entity.PedidoPagamentoEntity;
import com.fiap.mekano.billing.infrastructure.mapper.PedidoPagamentoEntityMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PedidoPagamentoRepositoryAdapter implements PedidoPagamentoRepositoryPort {

    private final EntityManager entityManager;
    private final PedidoPagamentoEntityMapper mapper;

    @Inject
    public PedidoPagamentoRepositoryAdapter(EntityManager entityManager, PedidoPagamentoEntityMapper mapper) {
        this.entityManager = entityManager;
        this.mapper = mapper;
    }

    @Override
    public PedidoPagamento save(PedidoPagamento pedido) {
        PedidoPagamentoEntity entity = buscarEntity(pedido.getUuid()).orElse(null);
        if (entity == null) {
            entityManager.persist(mapper.toEntity(pedido));
            entityManager.flush();
        } else {
            mapper.atualizarEntity(entity, pedido);
            entityManager.flush();
        }
        return pedido;
    }

    @Override
    public Optional<PedidoPagamento> findByUuid(UUID uuid) {
        return buscarEntity(uuid).map(mapper::toDomain);
    }

    @Override
    public Optional<PedidoPagamento> findByUuidForUpdate(UUID uuid) {
        return consultar("p.uuid = :valor", uuid)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public Optional<PedidoPagamento> findByOrcamentoUuid(UUID orcamentoUuid) {
        // Mais recente primeiro: o orçamento pode ter vários pedidos ao longo do tempo (RN-025).
        return entityManager.createQuery(
                        "select p from PedidoPagamentoEntity p where p.orcamentoUuid = :valor "
                                + "order by p.criadoEm desc, p.id desc", PedidoPagamentoEntity.class)
                .setParameter("valor", orcamentoUuid)
                .setMaxResults(1)
                .getResultStream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public List<PedidoPagamento> findByOrdemServicoUuid(UUID ordemServicoUuid) {
        return entityManager.createQuery(
                        "select p from PedidoPagamentoEntity p where p.ordemServicoUuid = :valor "
                                + "order by p.criadoEm desc", PedidoPagamentoEntity.class)
                .setParameter("valor", ordemServicoUuid)
                .getResultStream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<PedidoPagamento> findByMercadoPagoOrderId(String mercadoPagoOrderId) {
        return consultar("p.mercadoPagoOrderId = :valor", mercadoPagoOrderId)
                .getResultStream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public Optional<PedidoPagamento> findByExternalReference(String externalReference) {
        return consultar("p.externalReference = :valor", externalReference)
                .getResultStream()
                .findFirst()
                .map(mapper::toDomain);
    }

    private Optional<PedidoPagamentoEntity> buscarEntity(UUID uuid) {
        return consultar("p.uuid = :valor", uuid).getResultStream().findFirst();
    }

    private jakarta.persistence.TypedQuery<PedidoPagamentoEntity> consultar(String condicao, Object valor) {
        return entityManager.createQuery(
                        "select p from PedidoPagamentoEntity p where " + condicao, PedidoPagamentoEntity.class)
                .setParameter("valor", valor);
    }
}
