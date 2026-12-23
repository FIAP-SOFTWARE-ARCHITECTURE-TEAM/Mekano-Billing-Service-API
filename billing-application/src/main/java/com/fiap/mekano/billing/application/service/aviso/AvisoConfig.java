package com.fiap.mekano.billing.application.service.aviso;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** Configuração dos avisos por WhatsApp (RN-028, RN-061). Nenhum segredo fica no repositório. */
@ConfigMapping(prefix = "mekano.aviso")
public interface AvisoConfig {

    /** Número da recepção: 10 ou 11 dígitos, com DDD e sem DDI (RN-061). */
    @WithName("numero-recepcao")
    Optional<String> numeroRecepcao();

    /** Intervalos dos 3 reenvios: após 1, 5 e 15 minutos (decidido na CR-005). */
    @WithName("intervalos-reenvio")
    @WithDefault("1m,5m,15m")
    List<Duration> intervalosReenvio();

    @WithName("lote-maximo")
    @WithDefault("20")
    int loteMaximo();
}
