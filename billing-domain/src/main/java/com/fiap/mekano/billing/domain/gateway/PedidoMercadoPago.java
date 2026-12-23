package com.fiap.mekano.billing.domain.gateway;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.ValidacaoException;

public record PedidoMercadoPago(
        String orderId,
        String status,
        String statusDetail,
        String qrData
) {

    public PedidoMercadoPago {
        if (orderId == null || orderId.isBlank()) {
            throw new ValidacaoException("identificador do pedido no Mercado Pago é obrigatório");
        }
        orderId = orderId.strip();
        status = status == null ? null : status.strip();
        statusDetail = statusDetail == null ? null : statusDetail.strip();
        qrData = qrData == null || qrData.isBlank() ? null : qrData.strip();
    }
}
