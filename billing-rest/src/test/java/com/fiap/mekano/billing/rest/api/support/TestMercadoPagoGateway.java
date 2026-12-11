package com.fiap.mekano.billing.rest.api.support;

import com.fiap.mekano.billing.domain.exception.MercadoPagoException;
import com.fiap.mekano.billing.domain.gateway.CriarPedidoQrCommand;
import com.fiap.mekano.billing.domain.gateway.PedidoMercadoPago;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Alternative
@Priority(1)
@ApplicationScoped
public class TestMercadoPagoGateway implements MercadoPagoGatewayPort {

    private final Map<String, PedidoMercadoPago> pedidos = new ConcurrentHashMap<>();
    private final Set<String> pagos = ConcurrentHashMap.newKeySet();

    @Override
    public PedidoMercadoPago criarPedidoQr(CriarPedidoQrCommand command) {
        String orderId = "TEST-" + UUID.randomUUID();
        PedidoMercadoPago pedido = new PedidoMercadoPago(orderId, "created", "created",
                "00020126580014BR.GOV.BCB.PIX0136" + UUID.randomUUID() + "6304ABCD");
        pedidos.put(orderId, pedido);
        return pedido;
    }

    @Override
    public PedidoMercadoPago consultarPedido(String orderId) {
        PedidoMercadoPago pedido = pedidos.get(orderId);
        if (pedido == null) {
            throw new MercadoPagoException("pedido " + orderId + " não encontrado no gateway de teste");
        }
        if (pagos.contains(orderId)) {
            return new PedidoMercadoPago(orderId, "processed", "accredited", pedido.qrData());
        }
        return pedido;
    }

    @Override
    public void cancelarPedido(String orderId) {
        consultarPedido(orderId);
        pedidos.put(orderId, new PedidoMercadoPago(orderId, "canceled", "canceled", null));
    }

    @Override
    public String listarPos(String externalId, String externalStoreId) {
        return """
                {"paging":{"total":1,"offset":0,"limit":30},"data":[{"id":1,"name":"Caixa Teste","external_id":"%s","external_store_id":"%s"}]}
                """.formatted(
                externalId == null ? "POS-TESTE" : externalId,
                externalStoreId == null ? "LOJA-TESTE" : externalStoreId);
    }

    @Override
    public String listarLojas(String externalId) {
        return """
                {"paging":{"total":1,"offset":0,"limit":30},"results":[{"id":"1","name":"Loja Teste","external_id":"%s"}]}
                """.formatted(externalId == null ? "LOJA-TESTE" : externalId);
    }

    @Override
    public boolean permiteSimulacao() {
        return true;
    }

    public void marcarComoPago(String orderId) {
        pagos.add(orderId);
    }
}
