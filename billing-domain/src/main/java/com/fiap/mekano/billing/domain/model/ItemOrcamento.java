package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;

public record ItemOrcamento(String descricao, Quantidade quantidade, Dinheiro valorUnitario) {

    public ItemOrcamento {
        if (descricao == null || descricao.isBlank()) {
            throw new DomainException("descrição do item é obrigatória");
        }
        descricao = descricao.strip();
        if (quantidade == null) {
            throw new DomainException("quantidade não pode ser nula");
        }
        if (valorUnitario == null) {
            throw new DomainException("valor unitário não pode ser nulo");
        }
    }

    public Dinheiro calcularSubtotal() {
        return valorUnitario.multiplicar(quantidade);
    }
}
