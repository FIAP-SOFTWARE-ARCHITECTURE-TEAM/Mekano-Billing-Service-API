package com.fiap.mekano.billing.domain.event;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.ValidacaoException;

import java.util.UUID;

/**
 * Evento interno disparado após o commit do pedido de pagamento local.
 * O observer pós-commit é responsável por chamar o gateway do Mercado Pago.
 */
public record PedidoPagamentoCriadoEvent(UUID pedidoPagamentoUuid) {

    public PedidoPagamentoCriadoEvent {
        if (pedidoPagamentoUuid == null) {
            throw new ValidacaoException("uuid do pedido de pagamento é obrigatório");
        }
    }
}
