package com.fiap.mekano.billing.rest.bdd;

import com.fiap.mekano.billing.domain.port.out.OrdemServicoConsultaPort;
import com.fiap.mekano.billing.infrastructure.os.FakeOrdemServicoConsulta;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Serviço de OS simulado: como o fake da aplicação, mas permite declarar uma OS inexistente (RN-018). */
@Alternative
@Priority(1)
@ApplicationScoped
public class TestOrdemServicoConsulta implements OrdemServicoConsultaPort {

    private final OrdemServicoConsultaPort fake = new FakeOrdemServicoConsulta();
    private final Set<UUID> inexistentes = ConcurrentHashMap.newKeySet();

    @Override
    public Optional<OrdemServicoConsultada> consultar(UUID ordemServicoUuid) {
        return inexistentes.contains(ordemServicoUuid) ? Optional.empty() : fake.consultar(ordemServicoUuid);
    }

    public void declararInexistente(UUID ordemServicoUuid) {
        inexistentes.add(ordemServicoUuid);
    }
}
