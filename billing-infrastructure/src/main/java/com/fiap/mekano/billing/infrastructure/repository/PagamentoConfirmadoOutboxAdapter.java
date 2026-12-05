package com.fiap.mekano.billing.infrastructure.repository;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.port.out.PagamentoConfirmadoOutboxPort;
import com.fiap.mekano.billing.infrastructure.entity.OutboxEventEntity;
import com.fiap.mekano.billing.infrastructure.mapper.OutboxEventEntityMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

@ApplicationScoped
public class PagamentoConfirmadoOutboxAdapter implements PagamentoConfirmadoOutboxPort {

    private final EntityManager entityManager;
    private final OutboxEventEntityMapper mapper;

    @Inject
    public PagamentoConfirmadoOutboxAdapter(EntityManager entityManager, OutboxEventEntityMapper mapper) {
        this.entityManager = entityManager;
        this.mapper = mapper;
    }

    @Override
    public void registrar(PagamentoConfirmadoEvent evento) {
        OutboxEventEntity entity = mapper.toEntity(evento);
        entityManager.persist(entity);
    }
}
