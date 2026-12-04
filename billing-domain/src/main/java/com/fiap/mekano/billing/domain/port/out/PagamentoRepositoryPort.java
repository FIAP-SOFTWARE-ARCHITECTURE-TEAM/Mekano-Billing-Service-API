package com.fiap.mekano.billing.domain.port.out;

import com.fiap.mekano.billing.domain.model.Pagamento;

import java.util.Optional;
import java.util.UUID;

public interface PagamentoRepositoryPort {

    Pagamento save(Pagamento pagamento);

    Optional<Pagamento> findByUuid(UUID uuid);

    Optional<Pagamento> findByUuidForUpdate(UUID uuid);

    Optional<Pagamento> findByOrcamentoUuid(UUID orcamentoUuid);
}
