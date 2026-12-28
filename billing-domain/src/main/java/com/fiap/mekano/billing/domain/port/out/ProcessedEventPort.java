package com.fiap.mekano.billing.domain.port.out;

import java.util.UUID;

/** Idempotência do consumo por eventId, gravada na mesma transação da mudança de negócio (RN-029). */
public interface ProcessedEventPort {

    /** Registra o evento; devolve {@code false} se ele já havia sido processado. */
    boolean registrarSeNovo(UUID eventId, String tipoEvento);
}
