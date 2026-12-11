package com.fiap.mekano.billing.domain.port.out;

import com.fiap.mekano.billing.domain.model.Orcamento;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrcamentoRepositoryPort {

    Orcamento save(Orcamento orcamento);

    Optional<Orcamento> findByUuid(UUID uuid);

    Optional<Orcamento> findByUuidForUpdate(UUID uuid);

    List<Orcamento> findByOrdemServicoUuid(UUID ordemServicoUuid);
}
