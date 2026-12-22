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

    private static final String SELECAO = "select p from PedidoPagamentoEntity p where ";
    private static final String POR_UUID = SELECAO + "p.uuid = :valor";
    private static final String POR_MERCADO_PAGO_ORDER_ID = SELECAO + "p.mercadoPagoOrderId = :valor";
    private static final String POR_EXTERNAL_REFERENCE = SELECAO + "p.externalReference = :valor";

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
        return consultar(POR_UUID, uuid)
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
        return consultar(POR_MERCADO_PAGO_ORDER_ID, mercadoPagoOrderId)
                .getResultStream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public Optional<PedidoPagamento> findByExternalReference(String externalReference) {
        return consultar(POR_EXTERNAL_REFERENCE, externalReference)
                .getResultStream()
                .findFirst()
                .map(mapper::toDomain);
    }

    private Optional<PedidoPagamentoEntity> buscarEntity(UUID uuid) {
        return consultar(POR_UUID, uuid).getResultStream().findFirst();
    }

    private jakarta.persistence.TypedQuery<PedidoPagamentoEntity> consultar(String jpql, Object valor) {
        return entityManager.createQuery(jpql, PedidoPagamentoEntity.class)
                .setParameter("valor", valor);
    }
}
