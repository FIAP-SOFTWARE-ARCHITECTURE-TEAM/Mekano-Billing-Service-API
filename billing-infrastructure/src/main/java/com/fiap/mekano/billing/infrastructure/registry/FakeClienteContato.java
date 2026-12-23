package com.fiap.mekano.billing.infrastructure.registry;

import com.fiap.mekano.billing.domain.port.out.ClienteContatoPort;

import java.util.Optional;
import java.util.UUID;

/** Telefone fictício para ambiente local e testes (sugestão do seed do Registry, ARCHITECTURE §9.1 item 47). */
public class FakeClienteContato implements ClienteContatoPort {

    @Override
    public Optional<String> buscarTelefone(UUID clienteUuid) {
        return Optional.of("11999990001");
    }
}
