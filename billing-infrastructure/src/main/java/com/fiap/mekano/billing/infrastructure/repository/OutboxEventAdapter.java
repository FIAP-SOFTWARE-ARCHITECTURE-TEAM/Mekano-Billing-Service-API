package com.fiap.mekano.billing.infrastructure.repository;

import com.fiap.mekano.billing.domain.event.EventoSaida;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort;
import com.fiap.mekano.billing.infrastructure.entity.OutboxEventEntity;
import com.fiap.mekano.billing.infrastructure.mapper.OutboxEventEntityMapper;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class OutboxEventAdapter implements EventoSaidaPort, OutboxRelayPort {

    /**
     * Chave do advisory lock que garante um relay por vez entre réplicas: com SKIP LOCKED sozinho, uma réplica
     * poderia publicar um evento mais novo de uma OS enquanto a outra segura o mais antigo, quebrando a ordem.
     */
    static final long CHAVE_LOCK_RELAY = 7_464_001L;

    private static final int SKIP_LOCKED = -2;
    private static final int TAMANHO_MAXIMO_ERRO = 500;

    private final EntityManager entityManager;
    private final OutboxEventEntityMapper mapper;

    @Inject
    public OutboxEventAdapter(EntityManager entityManager, OutboxEventEntityMapper mapper) {
        this.entityManager = entityManager;
        this.mapper = mapper;
    }

    @Override
    public void registrar(EventoSaida evento) {
        entityManager.persist(mapper.toEntity(evento));
    }

    @Override
    public List<EventoPendente> buscarPendentesForUpdate(int limite) {
        if (!obterLockDoRelay()) {
            Log.debug("Outro relay do outbox está ativo; ciclo ignorado nesta réplica");
            return List.of();
        }
        return entityManager.createQuery(
                        "select e from OutboxEventEntity e where e.status = 'PENDING' "
                                + "order by e.occurredAt, e.id", OutboxEventEntity.class)
                .setMaxResults(limite)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .setHint("jakarta.persistence.lock.timeout", SKIP_LOCKED)
                .getResultStream()
                .map(entity -> new EventoPendente(entity.eventId, entity.eventType,
                        entity.payload.hasNonNull("osUuid") ? UUID.fromString(entity.payload.get("osUuid").asText())
                                : null,
                        entity.payload.toString(), entity.attempts, entity.nextAttemptAt,
                        entity.traceParent, entity.correlationId))
                .toList();
    }

    /** Lock de transação (liberado no commit/rollback do ciclo do relay); falso quando outra réplica o detém. */
    private boolean obterLockDoRelay() {
        Object obtido = entityManager.createNativeQuery("select pg_try_advisory_xact_lock(:chave)")
                .setParameter("chave", CHAVE_LOCK_RELAY)
                .getSingleResult();
        return Boolean.TRUE.equals(obtido);
    }

    @Override
    public void marcarPublicado(UUID eventId) {
        OutboxEventEntity entity = buscar(eventId);
        entity.status = "PUBLISHED";
        entity.publishedAt = LocalDateTime.now(ZoneOffset.UTC);
        entity.lastError = null;
        entity.nextAttemptAt = null;
    }

    @Override
    public boolean registrarFalha(UUID eventId, String erro, int maximoTentativas,
                                  LocalDateTime proximaTentativaEm) {
        OutboxEventEntity entity = buscar(eventId);
        entity.attempts++;
        entity.lastError = erro == null ? null : erro.substring(0, Math.min(erro.length(), TAMANHO_MAXIMO_ERRO));
        if (entity.attempts >= maximoTentativas) {
            entity.status = "FAILED";
            entity.nextAttemptAt = null;
            return true;
        }
        entity.nextAttemptAt = proximaTentativaEm;
        return false;
    }

    private OutboxEventEntity buscar(UUID eventId) {
        return entityManager.createQuery(
                        "select e from OutboxEventEntity e where e.eventId = :eventId", OutboxEventEntity.class)
                .setParameter("eventId", eventId)
                .getSingleResult();
    }
}
