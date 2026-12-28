package com.fiap.mekano.billing.domain.port.out;

import com.fiap.mekano.billing.domain.event.EventoSaida;

/** Grava o evento no outbox, na mesma transação da mudança de negócio (RN-029). */
public interface EventoSaidaPort {

    void registrar(EventoSaida evento);
}
