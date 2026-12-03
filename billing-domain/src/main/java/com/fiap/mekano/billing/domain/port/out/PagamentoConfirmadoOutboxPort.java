package com.fiap.mekano.billing.domain.port.out;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;

public interface PagamentoConfirmadoOutboxPort {

    void registrar(PagamentoConfirmadoEvent evento);
}
