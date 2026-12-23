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
@Table(name = "orcamentos")
public class OrcamentoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true)
    public UUID uuid;

    @Column(name = "ordem_servico_uuid")
    public UUID ordemServicoUuid;

    @Column(name = "cliente_uuid")
    public UUID clienteUuid;

    @Column(nullable = false, length = 10)
    public String tipo;

    @Column(name = "orcamento_origem_uuid")
    public UUID orcamentoOrigemUuid;

    @Column(name = "substituido_por_uuid")
    public UUID substituidoPorUuid;

    @Column(name = "motivo_reprovacao", length = 255)
    public String motivoReprovacao;

    @Column(nullable = false, length = 255)
    public String descricao;

    @Column(name = "valor_total", nullable = false, precision = 19, scale = 2)
    public BigDecimal valorTotal;

    @Column(nullable = false, length = 30)
    public String status;

    @Column(name = "criado_em", nullable = false)
    public LocalDateTime criadoEm;

    @Column(name = "expira_em")
    public LocalDateTime expiraEm;
}
