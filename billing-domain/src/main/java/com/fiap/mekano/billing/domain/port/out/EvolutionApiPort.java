package com.fiap.mekano.billing.domain.port.out;

/** Envio de texto por WhatsApp pela Evolution API (RN-028). O número já vem com DDI. */
public interface EvolutionApiPort {

    /** @throws RuntimeException quando a Evolution API recusa ou não responde */
    void enviarTexto(String numeroComDdi, String texto);
}
