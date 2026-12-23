package com.fiap.mekano.billing.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "itens_orcamento")
public class ItemOrcamentoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true)
    public UUID uuid;

    @Column(name = "orcamento_id", nullable = false)
    public Long orcamentoId;

    @Column(nullable = false, length = 255)
    public String descricao;

    @Column(nullable = false)
    public long quantidade;

    @Column(name = "valor_unitario", nullable = false, precision = 19, scale = 2)
    public BigDecimal valorUnitario;

    @Column(length = 10)
    public String tipo;

    @Column(name = "referencia_uuid")
    public UUID referenciaUuid;
}
