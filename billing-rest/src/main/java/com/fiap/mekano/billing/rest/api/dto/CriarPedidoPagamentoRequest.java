package com.fiap.mekano.billing.rest.api.dto;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.util.UUID;

@Schema(name = "CriarPedidoPagamentoRequest",
        description = "Identifica o orçamento aprovado que originará o pedido de pagamento. "
                + "Informe orcamentoUuid OU ordemServicoUuid (ao menos um).")
public record CriarPedidoPagamentoRequest(
        @Schema(description = "UUID da Ordem de Serviço (OS) no serviço de OS, externo ao Billing. "
                + "Use quando o integrador conhece apenas a OS: o Billing localiza o orçamento APROVADO "
                + "vinculado a ela. Se informado junto com orcamentoUuid, os dois precisam pertencer "
                + "à mesma OS.",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID ordemServicoUuid,
        @Schema(description = "UUID interno do orçamento no Billing. Quando informado, o orçamento precisa "
                + "existir, estar APROVADO e vinculado a uma OS. Obrigatório quando ordemServicoUuid "
                + "não for informado.",
                example = "9b2f7c1e-4a3d-4e6f-8c21-5d0e9a7b3c14")
        UUID orcamentoUuid
) {
}
