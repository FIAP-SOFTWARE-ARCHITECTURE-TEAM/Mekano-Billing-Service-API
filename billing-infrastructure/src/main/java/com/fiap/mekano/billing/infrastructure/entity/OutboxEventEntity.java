package com.fiap.mekano.billing.infrastructure.entity;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "outbox_events")
public class OutboxEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true)
    public UUID uuid;

    @Column(name = "event_id", nullable = false, unique = true)
    public UUID eventId;

    @Column(name = "event_type", nullable = false, length = 120)
    public String eventType;

    @Column(name = "aggregate_uuid", nullable = false)
    public UUID aggregateUuid;

    /** Envelope completo do evento (eventId, eventType, version, osUuid, occurredAt e campos do tipo). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    public JsonNode payload;

    @Column(name = "occurred_at", nullable = false)
    public LocalDateTime occurredAt;

    @Column(nullable = false, length = 20)
    public String status;

    @Column(nullable = false)
    public int attempts;

    @Column(name = "last_error", length = 500)
    public String lastError;

    /** Backoff do relay: só republica a partir deste instante (UTC); null = elegível de imediato. */
    @Column(name = "next_attempt_at")
    public LocalDateTime nextAttemptAt;

    @Column(name = "published_at")
    public LocalDateTime publishedAt;

    /** Contexto W3C e correlacao de quem gravou o evento, para o relay propagar (RN-056). */
    @Column(name = "trace_parent", length = 55)
    public String traceParent;

    @Column(name = "correlation_id", length = 100)
    public String correlationId;
}
