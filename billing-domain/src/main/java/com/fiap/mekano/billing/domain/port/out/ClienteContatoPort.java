package com.fiap.mekano.billing.domain.port.out;

import java.util.Optional;
import java.util.UUID;

/** Consulta o telefone do cliente no Registry (RN-061); o Billing não o guarda. */
public interface ClienteContatoPort {

    /** @return telefone de 10 ou 11 dígitos sem DDI; vazio se o cliente não tem telefone */
    Optional<String> buscarTelefone(UUID clienteUuid);
}
