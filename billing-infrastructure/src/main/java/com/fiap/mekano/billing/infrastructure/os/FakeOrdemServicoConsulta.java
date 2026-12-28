package com.fiap.mekano.billing.infrastructure.os;

import com.fiap.mekano.billing.domain.port.out.OrdemServicoConsultaPort;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * Ambiente local e testes: toda OS informada é considerada existente (sem chamada à OS), com um cliente
 * fictício determinístico por OS.
 */
public class FakeOrdemServicoConsulta implements OrdemServicoConsultaPort {

    @Override
    public Optional<OrdemServicoConsultada> consultar(UUID ordemServicoUuid) {
        UUID cliente = UUID.nameUUIDFromBytes(("cliente-fake:" + ordemServicoUuid).getBytes(StandardCharsets.UTF_8));
        return Optional.of(new OrdemServicoConsultada(ordemServicoUuid, cliente));
    }
}
