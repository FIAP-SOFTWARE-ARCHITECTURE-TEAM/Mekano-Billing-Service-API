package com.fiap.mekano.billing.domain.port.out;

import com.fiap.mekano.billing.domain.model.AvisoWhatsapp;
import com.fiap.mekano.billing.domain.model.DestinatarioAviso;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AvisoWhatsappRepositoryPort {

    AvisoWhatsapp save(AvisoWhatsapp aviso);

    Optional<AvisoWhatsapp> findByEventIdAndDestinatario(UUID eventId, DestinatarioAviso destinatario);

    /** Avisos PENDENTE, ou FALHA com PROXIMA_TENTATIVA_EM vencida, bloqueados para o job de envio. */
    List<AvisoWhatsapp> findParaEnvioForUpdate(LocalDateTime agora, int limite);
}
