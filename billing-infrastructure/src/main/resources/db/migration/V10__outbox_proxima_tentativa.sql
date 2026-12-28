-- RN-029: backoff por evento no relay do outbox. NEXT_ATTEMPT_AT guarda o instante (UTC) a partir do qual
-- o evento PENDING pode ser publicado de novo depois de uma falha; NULL = elegível de imediato.
ALTER TABLE outbox_events ADD COLUMN next_attempt_at TIMESTAMP;
