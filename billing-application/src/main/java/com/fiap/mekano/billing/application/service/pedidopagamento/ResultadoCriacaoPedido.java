package com.fiap.mekano.billing.application.service.pedidopagamento;

import com.fiap.mekano.billing.domain.model.PedidoPagamento;

public record ResultadoCriacaoPedido(PedidoPagamento pedido, boolean novo) {
}
