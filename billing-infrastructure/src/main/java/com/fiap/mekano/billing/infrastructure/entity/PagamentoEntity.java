package com.fiap.mekano.billing.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "pagamentos")
public class PagamentoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true)
    public UUID uuid;

    @Column(name = "orcamento_uuid", nullable = false, unique = true)
    public UUID orcamentoUuid;

    @Column(nullable = false, precision = 19, scale = 2)
    public BigDecimal valor;

    @Column(nullable = false, length = 30)
    public String status;

    @Column(name = "referencia_externa", length = 255)
    public String referenciaExterna;

    @Column(name = "criado_em", nullable = false)
    public LocalDateTime criadoEm;

    @Column(name = "confirmado_em")
    public LocalDateTime confirmadoEm;
}
