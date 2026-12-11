package com.fiap.mekano.billing.infrastructure.mapper;

import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.infrastructure.entity.PedidoPagamentoEntity;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class PedidoPagamentoEntityMapper {

    public PedidoPagamentoEntity toEntity(PedidoPagamento pedido) {
        PedidoPagamentoEntity entity = new PedidoPagamentoEntity();
        entity.uuid = pedido.getUuid();
        entity.orcamentoUuid = pedido.getOrcamentoUuid();
        entity.ordemServicoUuid = pedido.getOrdemServicoUuid();
        entity.mercadoPagoOrderId = pedido.getMercadoPagoOrderId();
        entity.externalReference = pedido.getExternalReference();
        entity.idempotencyKey = pedido.getIdempotencyKey();
        entity.valor = pedido.getValor().valor();
        entity.descricao = pedido.getDescricao();
        entity.status = pedido.getStatus().name();
        entity.statusDetail = pedido.getStatusDetail();
        entity.qrData = pedido.getQrData();
        entity.erroMensagem = pedido.getErroMensagem();
        entity.criadoEm = pedido.getCriadoEm();
        entity.atualizadoEm = pedido.getAtualizadoEm();
        entity.pagoEm = pedido.getPagoEm();
        entity.expiraEm = pedido.getExpiraEm();
        entity.ultimaSincronizacaoEm = pedido.getUltimaSincronizacaoEm();
        return entity;
    }

    public PedidoPagamento toDomain(PedidoPagamentoEntity entity) {
        return PedidoPagamento.reconstituir(
                entity.uuid,
                entity.orcamentoUuid,
                entity.ordemServicoUuid,
                new Dinheiro(entity.valor),
                entity.descricao,
                entity.externalReference,
                entity.idempotencyKey,
                StatusPedidoPagamento.valueOf(entity.status),
                entity.mercadoPagoOrderId,
                entity.qrData,
                entity.statusDetail,
                entity.erroMensagem,
                entity.criadoEm,
                entity.atualizadoEm,
                entity.pagoEm,
                entity.expiraEm,
                entity.ultimaSincronizacaoEm);
    }

    public void atualizarEntity(PedidoPagamentoEntity entity, PedidoPagamento pedido) {
        entity.mercadoPagoOrderId = pedido.getMercadoPagoOrderId();
        entity.status = pedido.getStatus().name();
        entity.statusDetail = pedido.getStatusDetail();
        entity.qrData = pedido.getQrData();
        entity.erroMensagem = pedido.getErroMensagem();
        entity.atualizadoEm = pedido.getAtualizadoEm();
        entity.pagoEm = pedido.getPagoEm();
        entity.ultimaSincronizacaoEm = pedido.getUltimaSincronizacaoEm();
    }
}
