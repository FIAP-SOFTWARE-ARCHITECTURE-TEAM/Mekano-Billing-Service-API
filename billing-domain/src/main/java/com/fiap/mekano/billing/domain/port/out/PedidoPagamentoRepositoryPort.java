package com.fiap.mekano.billing.domain.port.out;

import com.fiap.mekano.billing.domain.model.PedidoPagamento;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PedidoPagamentoRepositoryPort {

    PedidoPagamento save(PedidoPagamento pedido);

    Optional<PedidoPagamento> findByUuid(UUID uuid);

    Optional<PedidoPagamento> findByUuidForUpdate(UUID uuid);

    Optional<PedidoPagamento> findByOrcamentoUuid(UUID orcamentoUuid);

    List<PedidoPagamento> findByOrdemServicoUuid(UUID ordemServicoUuid);

    Optional<PedidoPagamento> findByMercadoPagoOrderId(String mercadoPagoOrderId);

    Optional<PedidoPagamento> findByExternalReference(String externalReference);
}
