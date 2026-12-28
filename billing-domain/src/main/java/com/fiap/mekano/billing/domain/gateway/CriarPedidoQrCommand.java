package com.fiap.mekano.billing.domain.gateway;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.ValidacaoException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;

import java.time.LocalDateTime;

/**
 * Dados de negócio necessários para criar um pedido de QR Code dinâmico no Mercado Pago.
 * Configurações do gateway (POS, URL de notificação e token) são resolvidas pelo adapter.
 */
public record CriarPedidoQrCommand(
        Dinheiro valor,
        String descricao,
        String externalReference,
        String idempotencyKey,
        LocalDateTime expiraEm
) {

    public CriarPedidoQrCommand {
        if (valor == null || valor.ehZero()) {
            throw new ValidacaoException("valor do pedido deve ser maior que zero");
        }
        if (descricao == null || descricao.isBlank()) {
            throw new ValidacaoException("descrição do pedido é obrigatória");
        }
        if (externalReference == null || externalReference.isBlank()) {
            throw new ValidacaoException("referência externa do pedido é obrigatória");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ValidacaoException("chave de idempotência do pedido é obrigatória");
        }
        if (expiraEm == null) {
            throw new ValidacaoException("data de expiração do pedido é obrigatória");
        }
    }
}
