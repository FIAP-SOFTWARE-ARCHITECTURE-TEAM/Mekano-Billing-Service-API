package com.fiap.mekano.billing.infrastructure.evolution;

import com.fiap.mekano.billing.domain.port.out.EvolutionApiPort;
import io.quarkus.logging.Log;

/** Evolution API simulada para ambiente local e testes: não chama a rede e não registra o número. */
public class FakeEvolutionApi implements EvolutionApiPort {

    @Override
    public void enviarTexto(String numeroComDdi, String texto) {
        Log.infof("WhatsApp simulado (sem chamada à Evolution API): %d caracteres", texto.length());
    }
}
