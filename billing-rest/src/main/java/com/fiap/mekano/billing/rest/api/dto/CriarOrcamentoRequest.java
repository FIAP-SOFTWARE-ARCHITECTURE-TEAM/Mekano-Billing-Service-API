package com.fiap.mekano.billing.rest.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.util.List;
import java.util.UUID;

@Schema(name = "CriarOrcamentoRequest", description = "Dados para criação de um orçamento.")
public record CriarOrcamentoRequest(
        @Schema(description = "Descrição do orçamento.", example = "Serviço de freios")
        @NotBlank @Size(max = 255) String descricao,
        @Schema(description = "Itens do orçamento; deve haver ao menos um.")
        @NotEmpty @Size(max = 100) List<@NotNull @Valid ItemOrcamentoRequest> itens,
        @Schema(description = "UUID da Ordem de Serviço (OS) no serviço de OS, externo ao Billing. "
                + "Opcional; quando informado, vincula o orçamento à OS e ativa expiração em 72 horas.",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID ordemServicoUuid
) {
}
