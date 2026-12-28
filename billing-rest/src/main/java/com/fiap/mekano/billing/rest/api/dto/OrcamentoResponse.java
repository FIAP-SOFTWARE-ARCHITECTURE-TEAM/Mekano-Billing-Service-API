package com.fiap.mekano.billing.rest.api.dto;

import com.fiap.mekano.billing.domain.model.Orcamento;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Schema(name = "OrcamentoResponse", description = "Orçamento do Billing.")
public record OrcamentoResponse(
        @Schema(description = "UUID interno do orçamento no Billing. É este valor que deve ser usado em "
                + "/orcamentos/{orcamentoUuid} e em pagamentos/pedidos. Não é o UUID da OS.",
                example = "9b2f7c1e-4a3d-4e6f-8c21-5d0e9a7b3c14")
        UUID uuid,
        @Schema(description = "UUID da Ordem de Serviço (OS) no serviço de OS, externo ao Billing.",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID ordemServicoUuid,
        @Schema(description = "Tipo: INICIAL ou ADENDO (RN-020).", example = "INICIAL")
        String tipo,
        @Schema(description = "Orçamento aprovado que o adendo complementa; nulo no inicial.")
        UUID orcamentoOrigemUuid,
        @Schema(description = "Descrição do orçamento.", example = "Serviço de freios")
        String descricao,
        @Schema(description = "Itens que compõem o orçamento.")
        List<ItemOrcamentoResponse> itens,
        @Schema(description = "Valor total do orçamento, em reais (BRL). No adendo, só os itens novos.",
                example = "150.00")
        BigDecimal valorTotal,
        @Schema(description = "Status do orçamento: PENDENTE, APROVADO, REPROVADO, EXPIRADO ou CANCELADO.",
                example = "PENDENTE")
        String status,
        @Schema(description = "Motivo opcional da reprovação (RN-019).")
        String motivoReprovacao,
        @Schema(description = "No orçamento CANCELADO, o orçamento que o substituiu (RN-043).")
        UUID substituidoPorUuid,
        @Schema(description = "Data/hora de criação (emissão) do orçamento, em UTC.")
        LocalDateTime criadoEm,
        @Schema(description = "Data/hora de expiração (72 h da emissão), em UTC. Presente apenas quando o "
                + "orçamento está vinculado a uma OS.")
        LocalDateTime expiraEm
) {
    public static OrcamentoResponse from(Orcamento orcamento) {
        List<ItemOrcamentoResponse> itens = orcamento.getItens().stream()
                .map(item -> new ItemOrcamentoResponse(
                        item.descricao(),
                        item.quantidade().valor(),
                        item.valorUnitario().valor(),
                        item.calcularSubtotal().valor()))
                .toList();
        return new OrcamentoResponse(
                orcamento.getUuid(),
                orcamento.getOrdemServicoUuid(),
                orcamento.getTipo().name(),
                orcamento.getOrcamentoOrigemUuid(),
                orcamento.getDescricao(),
                itens,
                orcamento.getValorTotal().valor(),
                orcamento.getStatus().name(),
                orcamento.getMotivoReprovacao(),
                orcamento.getSubstituidoPorUuid(),
                orcamento.getCriadoEm(),
                orcamento.getExpiraEm());
    }
}
