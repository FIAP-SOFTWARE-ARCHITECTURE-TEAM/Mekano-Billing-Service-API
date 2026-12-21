package com.fiap.mekano.billing.infrastructure.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "avisos_whatsapp")
public class AvisoWhatsappEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true)
    public UUID uuid;

    @Column(name = "event_id", nullable = false)
    public UUID eventId;

    @Column(name = "tipo_aviso", nullable = false, length = 40)
    public String tipoAviso;

    @Column(name = "ordem_servico_uuid", nullable = false)
    public UUID ordemServicoUuid;

    @Column(name = "cliente_uuid")
    public UUID clienteUuid;

    @Column(nullable = false, length = 10)
    public String destinatario;

    @Column(nullable = false, length = 500)
    public String texto;

    @Column(nullable = false, length = 20)
    public String status;

    @Column(nullable = false)
    public int tentativas;

    @Column(name = "ultimo_erro", length = 500)
    public String ultimoErro;

    @Column(name = "proxima_tentativa_em")
    public LocalDateTime proximaTentativaEm;

    @Column(name = "criado_em", nullable = false)
    public LocalDateTime criadoEm;

    @Column(name = "enviado_em")
    public LocalDateTime enviadoEm;
}
