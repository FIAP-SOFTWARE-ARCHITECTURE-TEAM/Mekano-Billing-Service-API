package com.fiap.mekano.billing.infrastructure.repository;

import com.fiap.mekano.billing.domain.model.AvisoWhatsapp;
import com.fiap.mekano.billing.domain.model.DestinatarioAviso;
import com.fiap.mekano.billing.domain.model.StatusAviso;
import com.fiap.mekano.billing.domain.port.out.AvisoWhatsappRepositoryPort;
import com.fiap.mekano.billing.infrastructure.entity.AvisoWhatsappEntity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class AvisoWhatsappRepositoryAdapter implements AvisoWhatsappRepositoryPort {

    private static final int SKIP_LOCKED = -2;

    private final EntityManager entityManager;

    @Inject
    public AvisoWhatsappRepositoryAdapter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public AvisoWhatsapp save(AvisoWhatsapp aviso) {
        AvisoWhatsappEntity entity = entityManager.createQuery(
                        "select a from AvisoWhatsappEntity a where a.uuid = :uuid", AvisoWhatsappEntity.class)
                .setParameter("uuid", aviso.getUuid())
                .getResultStream()
                .findFirst()
                .orElseGet(() -> {
                    AvisoWhatsappEntity novo = new AvisoWhatsappEntity();
                    novo.uuid = aviso.getUuid();
                    novo.eventId = aviso.getEventId();
                    novo.tipoAviso = aviso.getTipoAviso();
                    novo.ordemServicoUuid = aviso.getOrdemServicoUuid();
                    novo.clienteUuid = aviso.getClienteUuid();
                    novo.destinatario = aviso.getDestinatario().name();
                    novo.texto = aviso.getTexto();
                    novo.criadoEm = aviso.getCriadoEm();
                    aplicar(novo, aviso);
                    entityManager.persist(novo);
                    return novo;
                });
        aplicar(entity, aviso);
        return aviso;
    }

    private static void aplicar(AvisoWhatsappEntity entity, AvisoWhatsapp aviso) {
        entity.status = aviso.getStatus().name();
        entity.tentativas = aviso.getTentativas();
        entity.ultimoErro = aviso.getUltimoErro();
        entity.proximaTentativaEm = aviso.getProximaTentativaEm();
        entity.enviadoEm = aviso.getEnviadoEm();
    }

    @Override
    public Optional<AvisoWhatsapp> findByEventIdAndDestinatario(UUID eventId, DestinatarioAviso destinatario) {
        return entityManager.createQuery(
                        "select a from AvisoWhatsappEntity a where a.eventId = :eventId "
                                + "and a.destinatario = :destinatario", AvisoWhatsappEntity.class)
                .setParameter("eventId", eventId)
                .setParameter("destinatario", destinatario.name())
                .getResultStream()
                .findFirst()
                .map(this::toDomain);
    }

    @Override
    public List<AvisoWhatsapp> findParaEnvioForUpdate(LocalDateTime agora, int limite) {
        return entityManager.createQuery(
                        "select a from AvisoWhatsappEntity a where a.status = 'PENDENTE' "
                                + "or (a.status = 'FALHA' and a.proximaTentativaEm <= :agora) "
                                + "order by a.criadoEm, a.id", AvisoWhatsappEntity.class)
                .setParameter("agora", agora)
                .setMaxResults(limite)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .setHint("jakarta.persistence.lock.timeout", SKIP_LOCKED)
                .getResultStream()
                .map(this::toDomain)
                .toList();
    }

    private AvisoWhatsapp toDomain(AvisoWhatsappEntity entity) {
        return AvisoWhatsapp.reconstituir(entity.uuid, entity.eventId, entity.tipoAviso,
                entity.ordemServicoUuid, entity.clienteUuid, DestinatarioAviso.valueOf(entity.destinatario),
                entity.texto, StatusAviso.valueOf(entity.status), entity.tentativas, entity.ultimoErro,
                entity.proximaTentativaEm, entity.criadoEm, entity.enviadoEm);
    }
}
