package com.fiap.mekano.billing.rest.api.dto;

import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Schema(name = "PedidoPagamentoResponse", description = "Pedido de pagamento com QR Code dinâmico.")
public record PedidoPagamentoResponse(
        @Schema(description = "UUID interno do pedido de pagamento no Billing. É este valor que deve ser "
                + "usado nas rotas /mercado-pago/pedidos/{pedidoUuid}. Não é o mercadoPagoOrderId, "
                + "nem o UUID do orçamento ou da OS.",
                example = "6f1e4b2a-8c3d-4a5e-9b7f-1d2c3e4f5a6b")
        UUID uuid,
        @Schema(description = "UUID da Ordem de Serviço (OS) no serviço de OS, derivado do orçamento.",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID ordemServicoUuid,
        @Schema(description = "UUID interno do orçamento no Billing.",
                example = "9b2f7c1e-4a3d-4e6f-8c21-5d0e9a7b3c14")
        UUID orcamentoUuid,
        @Schema(description = "Tipo do pagamento. Sempre `qr`.", example = "qr")
        String tipo,
        @Schema(description = "Modo do QR Code. Sempre `dynamic`.", example = "dynamic")
        String modo,
        @Schema(description = "Status atual do pedido: PENDENTE, AGUARDANDO_PAGAMENTO, PAGO, FALHA, "
                + "CANCELADO, EXPIRADO ou ESTORNADO.", example = "AGUARDANDO_PAGAMENTO")
        String status,
        @Schema(description = "Valor total do pedido, em reais (BRL).", example = "150.00")
        BigDecimal valor,
        @Schema(description = "Descrição enviada ao Mercado Pago.", example = "Serviço Mercado Pago")
        String descricao,
        @Schema(description = "Referência externa enviada ao Mercado Pago no formato MEKANO_<uuid-do-pedido>.",
                example = "MEKANO_6f1e4b2a-8c3d-4a5e-9b7f-1d2c3e4f5a6b")
        String externalReference,
        @Schema(description = "ID da order no Mercado Pago. Não é o UUID interno do pedido; "
                + "use-o apenas para correlacionar com o painel/API do Mercado Pago.",
                example = "01J8Y2Z4X6K7M9N0P1Q2R3S4T5")
        String mercadoPagoOrderId,
        @Schema(description = "Payload copia-e-cola do QR Code Pix, quando já gerado pelo Mercado Pago.")
        String qrData,
        @Schema(description = "Detalhe do status retornado pelo Mercado Pago.", example = "accredited")
        String statusDetail,
        @Schema(description = "Mensagem de erro quando o pedido está em FALHA.")
        String erroMensagem,
        @Schema(description = "true quando o status atual permite nova tentativa de criação no gateway "
                + "(PENDENTE ou FALHA).")
        boolean podeTentarNovamente,
        @Schema(description = "Data/hora de criação do pedido no Billing.")
        LocalDateTime criadoEm,
        @Schema(description = "Data/hora da última atualização do pedido.")
        LocalDateTime atualizadoEm,
        @Schema(description = "Data/hora da confirmação do pagamento, quando PAGO ou ESTORNADO.")
        LocalDateTime pagoEm,
        @Schema(description = "Data/hora de expiração do pedido/QR Code.")
        LocalDateTime expiraEm,
        @Schema(description = "Data/hora da última sincronização com o Mercado Pago.")
        LocalDateTime ultimaSincronizacaoEm
) {
    public static PedidoPagamentoResponse from(PedidoPagamento pedido) {
        return new PedidoPagamentoResponse(
                pedido.getUuid(),
                pedido.getOrdemServicoUuid(),
                pedido.getOrcamentoUuid(),
                PedidoPagamento.TIPO,
                PedidoPagamento.MODO,
                pedido.getStatus().name(),
                pedido.getValor().valor(),
                pedido.getDescricao(),
                pedido.getExternalReference(),
                pedido.getMercadoPagoOrderId(),
                pedido.getQrData(),
                pedido.getStatusDetail(),
                pedido.getErroMensagem(),
                pedido.podeTentarNovamente(),
                pedido.getCriadoEm(),
                pedido.getAtualizadoEm(),
                pedido.getPagoEm(),
                pedido.getExpiraEm(),
                pedido.getUltimaSincronizacaoEm());
    }
}
