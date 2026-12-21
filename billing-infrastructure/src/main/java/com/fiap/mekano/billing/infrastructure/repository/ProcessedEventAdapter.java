package com.fiap.mekano.billing.infrastructure.repository;

import com.fiap.mekano.billing.domain.port.out.ProcessedEventPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

import java.util.UUID;

@ApplicationScoped
public class ProcessedEventAdapter implements ProcessedEventPort {

    private final EntityManager entityManager;

    @Inject
    public ProcessedEventAdapter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public boolean registrarSeNovo(UUID eventId, String tipoEvento) {
        int inseridos = entityManager.createNativeQuery(
                        "insert into processed_events (evento_id, tipo_evento, processado_em) "
                                + "values (:eventoId, :tipo, (now() at time zone 'UTC')) "
                                + "on conflict (evento_id) do nothing")
                .setParameter("eventoId", eventId)
                .setParameter("tipo", tipoEvento)
                .executeUpdate();
        return inseridos > 0;
    }
}
