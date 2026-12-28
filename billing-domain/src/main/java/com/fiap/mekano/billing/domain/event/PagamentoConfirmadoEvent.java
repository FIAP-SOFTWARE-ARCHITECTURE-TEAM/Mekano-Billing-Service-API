package com.fiap.mekano.billing.domain.event;

import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.ValidacaoException;

import java.time.LocalDateTime;
import java.util.UUID;

public record PagamentoConfirmadoEvent(
        UUID pagamentoUuid,
        UUID orcamentoUuid,
        UUID ordemServicoUuid,
        String referenciaExterna,
        Dinheiro valor,
        LocalDateTime confirmadoEm
) {

    public PagamentoConfirmadoEvent {
        if (pagamentoUuid == null || orcamentoUuid == null || valor == null || confirmadoEm == null) {
            throw new ValidacaoException("identificadores, valor e data de confirmação são obrigatórios");
        }
        if (referenciaExterna == null || referenciaExterna.isBlank()) {
            throw new ValidacaoException("referência externa é obrigatória");
        }
        if (valor.ehZero()) {
            throw new ValidacaoException("evento de pagamento confirmado exige valor maior que zero");
        }
        referenciaExterna = referenciaExterna.strip();
    }
}
