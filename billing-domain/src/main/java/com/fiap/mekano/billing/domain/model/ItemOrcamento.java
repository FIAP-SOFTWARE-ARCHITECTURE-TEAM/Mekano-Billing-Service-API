package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.exception.ValidacaoException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;

import java.util.UUID;

public record ItemOrcamento(String descricao, Quantidade quantidade, Dinheiro valorUnitario,
                            TipoItem tipo, UUID referenciaUuid) {

    public ItemOrcamento {
        if (descricao == null || descricao.isBlank()) {
            throw new ValidacaoException("descrição do item é obrigatória");
        }
        descricao = descricao.strip();
        if (quantidade == null) {
            throw new ValidacaoException("quantidade não pode ser nula");
        }
        if (valorUnitario == null) {
            throw new ValidacaoException("valor unitário não pode ser nulo");
        }
        if (valorUnitario.ehZero()) {
            // ERR-005 (RN-021): valor unitário deve ser maior que zero.
            throw new ValidacaoException("valor unitário deve ser maior que zero");
        }
    }

    public ItemOrcamento(String descricao, Quantidade quantidade, Dinheiro valorUnitario) {
        this(descricao, quantidade, valorUnitario, null, null);
    }

    public Dinheiro calcularSubtotal() {
        return valorUnitario.multiplicar(quantidade);
    }
}
