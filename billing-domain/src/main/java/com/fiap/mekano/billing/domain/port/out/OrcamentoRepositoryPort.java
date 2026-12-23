package com.fiap.mekano.billing.domain.port.out;

import com.fiap.mekano.billing.domain.model.Orcamento;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrcamentoRepositoryPort {

    Orcamento save(Orcamento orcamento);

    Optional<Orcamento> findByUuid(UUID uuid);

    Optional<Orcamento> findByUuidForUpdate(UUID uuid);

    List<Orcamento> findByOrdemServicoUuid(UUID ordemServicoUuid);

    /** Orçamento inicial vigente (PENDENTE ou APROVADO) da OS (RN-018). */
    Optional<Orcamento> findVigenteInicialPorOrdemServico(UUID ordemServicoUuid);

    /** Orçamentos PENDENTE com prazo vencido, bloqueados para o job de expiração (RN-017). */
    List<Orcamento> findPendentesVencidosForUpdate(LocalDateTime agora, int limite);
}
