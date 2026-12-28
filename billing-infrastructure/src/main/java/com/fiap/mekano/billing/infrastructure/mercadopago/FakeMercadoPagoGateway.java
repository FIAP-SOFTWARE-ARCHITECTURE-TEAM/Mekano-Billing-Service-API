package com.fiap.mekano.billing.infrastructure.mercadopago;

import com.fiap.mekano.billing.domain.exception.MercadoPagoException;
import com.fiap.mekano.billing.domain.gateway.CriarPedidoQrCommand;
import com.fiap.mekano.billing.domain.gateway.PedidoMercadoPago;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gateway em memória para desenvolvimento local, testes e simulação de pagamento,
 * sem qualquer chamada externa ao Mercado Pago.
 */
public class FakeMercadoPagoGateway implements MercadoPagoGatewayPort {

    private static final String QR_PREFIXO = "00020126580014BR.GOV.BCB.PIX0136";
    private static final String QR_SUFIXO = "5204000053039865802BR5925MEKANO PAGAMENTOS6009SAO PAULO62070503***6304ABCD";

    private final Map<String, PedidoMercadoPago> pedidos = new ConcurrentHashMap<>();

    @Override
    public PedidoMercadoPago criarPedidoQr(CriarPedidoQrCommand command) {
        String orderId = "FAKE-" + UUID.randomUUID();
        PedidoMercadoPago pedido = new PedidoMercadoPago(orderId, "created", "created", gerarQrData());
        pedidos.put(orderId, pedido);
        return pedido;
    }

    @Override
    public PedidoMercadoPago consultarPedido(String orderId) {
        PedidoMercadoPago pedido = pedidos.get(orderId);
        if (pedido == null) {
            throw new MercadoPagoException("pedido " + orderId + " não encontrado no gateway fake");
        }
        return pedido;
    }

    @Override
    public void cancelarPedido(String orderId) {
        PedidoMercadoPago atual = consultarPedido(orderId);
        pedidos.put(orderId, new PedidoMercadoPago(
                atual.orderId(), "canceled", "canceled", atual.qrData()));
    }

    @Override
    public void estornarPedido(String orderId) {
        PedidoMercadoPago atual = pedidos.get(orderId);
        pedidos.put(orderId, new PedidoMercadoPago(
                orderId, "refunded", "refunded", atual == null ? null : atual.qrData()));
    }

    @Override
    public Map<String, Object> listarPos(String externalId, String externalStoreId) {
        return pagina("data", Map.of(
                "id", 1,
                "name", "Caixa Fake",
                "external_id", externalId == null ? "POS-FAKE" : externalId,
                "store_id", 1,
                "external_store_id", externalStoreId == null ? "LOJA-FAKE" : externalStoreId));
    }

    @Override
    public Map<String, Object> listarLojas(String externalId) {
        return pagina("results", Map.of(
                "id", "1",
                "name", "Loja Fake",
                "external_id", externalId == null ? "LOJA-FAKE" : externalId));
    }

    @Override
    public boolean permiteSimulacao() {
        return true;
    }

    /**
     * Usado apenas em testes para simular a confirmação de um pedido no gateway.
     */
    public void marcarComoPago(String orderId) {
        PedidoMercadoPago atual = consultarPedido(orderId);
        pedidos.put(orderId, new PedidoMercadoPago(
                atual.orderId(), "processed", "accredited", atual.qrData()));
    }

    private static Map<String, Object> pagina(String chave, Map<String, Object> item) {
        return Map.of(
                "paging", Map.of("total", 1, "offset", 0, "limit", 30),
                chave, List.of(item));
    }

    private String gerarQrData() {
        return QR_PREFIXO + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT) + QR_SUFIXO;
    }
}
