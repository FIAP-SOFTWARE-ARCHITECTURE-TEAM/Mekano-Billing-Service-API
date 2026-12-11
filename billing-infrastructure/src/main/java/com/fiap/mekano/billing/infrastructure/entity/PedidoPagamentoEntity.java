package com.fiap.mekano.billing.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "pedidos_pagamento")
public class PedidoPagamentoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true)
    public UUID uuid;

    @Column(name = "orcamento_uuid", nullable = false, unique = true)
    public UUID orcamentoUuid;

    @Column(name = "ordem_servico_uuid")
    public UUID ordemServicoUuid;

    @Column(name = "mercado_pago_order_id", length = 64, unique = true)
    public String mercadoPagoOrderId;

    @Column(name = "external_reference", nullable = false, length = 64, unique = true)
    public String externalReference;

    @Column(name = "idempotency_key", nullable = false, length = 120, unique = true)
    public String idempotencyKey;

    @Column(nullable = false, precision = 19, scale = 2)
    public BigDecimal valor;

    @Column(nullable = false, length = 255)
    public String descricao;

    @Column(nullable = false, length = 30)
    public String status;

    @Column(name = "status_detail", length = 120)
    public String statusDetail;

    @Column(name = "qr_data", columnDefinition = "text")
    public String qrData;

    @Column(name = "erro_mensagem", length = 500)
    public String erroMensagem;

    @Column(name = "criado_em", nullable = false)
    public LocalDateTime criadoEm;

    @Column(name = "atualizado_em", nullable = false)
    public LocalDateTime atualizadoEm;

    @Column(name = "pago_em")
    public LocalDateTime pagoEm;

    @Column(name = "expira_em")
    public LocalDateTime expiraEm;

    @Column(name = "ultima_sincronizacao_em")
    public LocalDateTime ultimaSincronizacaoEm;

    @Version
    @Column(nullable = false)
    public long versao;
}
