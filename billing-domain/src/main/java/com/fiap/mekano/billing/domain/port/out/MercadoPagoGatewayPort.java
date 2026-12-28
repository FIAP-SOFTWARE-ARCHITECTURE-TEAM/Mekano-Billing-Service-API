package com.fiap.mekano.billing.domain.port.out;

import com.fiap.mekano.billing.domain.gateway.CriarPedidoQrCommand;
import com.fiap.mekano.billing.domain.gateway.PedidoMercadoPago;
import java.util.Map;

/**
 * Porta de saída para o gateway do Mercado Pago (Orders API com QR Code dinâmico).
 */
public interface MercadoPagoGatewayPort {

    PedidoMercadoPago criarPedidoQr(CriarPedidoQrCommand command);

    PedidoMercadoPago consultarPedido(String orderId);

    void cancelarPedido(String orderId);

    /**
     * Estorno total do pedido já pago (RN-023 pagamento excedente, RN-004 cancelamento da OS).
     */
    void estornarPedido(String orderId);

    /**
     * Lista somente leitura de caixas (POS), com filtros opcionais por external_id e
     * external_store_id. Retorna o corpo JSON da API.
     */
    Map<String, Object> listarPos(String externalId, String externalStoreId);

    /**
     * Lista somente leitura de lojas, com filtro opcional por external_id. Retorna o corpo JSON da API.
     */
    Map<String, Object> listarLojas(String externalId);

    /**
     * Indica se o ambiente permite confirmar pagamentos manualmente (modo fake/dev/test).
     */
    boolean permiteSimulacao();
}
