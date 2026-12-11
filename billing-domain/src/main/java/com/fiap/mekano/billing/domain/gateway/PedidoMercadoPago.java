package com.fiap.mekano.billing.domain.gateway;

import com.fiap.mekano.billing.domain.exception.DomainException;

public record PedidoMercadoPago(
        String orderId,
        String status,
        String statusDetail,
        String qrData
) {

    public PedidoMercadoPago {
        if (orderId == null || orderId.isBlank()) {
            throw new DomainException("identificador do pedido no Mercado Pago é obrigatório");
        }
        orderId = orderId.strip();
        status = status == null ? null : status.strip();
        statusDetail = statusDetail == null ? null : statusDetail.strip();
        qrData = qrData == null || qrData.isBlank() ? null : qrData.strip();
    }
}
