package com.fiap.mekano.billing.domain.port.out;

import java.util.Optional;
import java.util.UUID;

/** Consulta síncrona da OS na criação manual do orçamento (RN-016, RN-018, ERR-032). */
public interface OrdemServicoConsultaPort {

    /** Dados da OS que o Billing usa: o cliente dono, para o aviso por WhatsApp (RN-016, RN-028; CR-010). */
    record OrdemServicoConsultada(UUID ordemServicoUuid, UUID clienteUuid) {
    }

    /**
     * @return a OS, ou vazio se ela não existe
     * @throws com.fiap.mekano.billing.domain.exception.ServicoIndisponivelException 503 se a OS não responde
     */
    Optional<OrdemServicoConsultada> consultar(UUID ordemServicoUuid);

    default boolean existe(UUID ordemServicoUuid) {
        return consultar(ordemServicoUuid).isPresent();
    }
}
