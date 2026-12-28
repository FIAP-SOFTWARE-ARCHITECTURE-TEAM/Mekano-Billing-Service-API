package com.fiap.mekano.billing.domain.port.out;

/** Alerta e métrica de falha definitiva (RN-048). */
public interface AlertaFalhaPort {

    void falhaDefinitivaAviso(String tipoAviso);

    void falhaDefinitivaOutbox(String eventType);

    void mensagemInvalida(String motivo);

    /** OS cancelada com pagamento manual confirmado: a recepção precisa estornar manualmente (RN-004, CR-010). */
    void estornoManualPendente(String ordemServicoUuid);
}
