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
import java.util.List;

@Alternative
@Priority(1)
@ApplicationScoped
public class TestMercadoPagoGateway implements MercadoPagoGatewayPort {

    private final Map<String, PedidoMercadoPago> pedidos = new ConcurrentHashMap<>();
    private final Set<String> pagos = ConcurrentHashMap.newKeySet();
    private final Set<String> estornados = ConcurrentHashMap.newKeySet();
    private final Set<String> reembolsados = ConcurrentHashMap.newKeySet();
    /** Situações informadas pelo Mercado Pago além de pago/estornado: [status, statusDetail]. */
    private final Map<String, String[]> situacoes = new ConcurrentHashMap<>();
    private volatile boolean simulacaoPermitida = true;
    private volatile boolean falharCriacao;

    @Override
    public PedidoMercadoPago criarPedidoQr(CriarPedidoQrCommand command) {
        if (falharCriacao) {
            throw new MercadoPagoException("falha simulada na criação do pedido");
        }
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
        if (reembolsados.contains(orderId)) {
            return new PedidoMercadoPago(orderId, "refunded", "refunded", pedido.qrData());
        }
        String[] situacao = situacoes.get(orderId);
        if (situacao != null) {
            return new PedidoMercadoPago(orderId, situacao[0], situacao[1], pedido.qrData());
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
    public Map<String, Object> listarPos(String externalId, String externalStoreId) {
        return pagina("data", Map.of(
                "id", 1,
                "name", "Caixa Teste",
                "external_id", externalId == null ? "POS-TESTE" : externalId,
                "external_store_id", externalStoreId == null ? "LOJA-TESTE" : externalStoreId));
    }

    @Override
    public Map<String, Object> listarLojas(String externalId) {
        return pagina("results", Map.of(
                "id", "1",
                "name", "Loja Teste",
                "external_id", externalId == null ? "LOJA-TESTE" : externalId));
    }

    private static Map<String, Object> pagina(String chave, Map<String, Object> item) {
        return Map.of("paging", Map.of("total", 1, "offset", 0, "limit", 30), chave, List.of(item));
    }

    @Override
    public void estornarPedido(String orderId) {
        consultarPedido(orderId);
        estornados.add(orderId);
    }

    public Set<String> estornados() {
        return estornados;
    }

    public void falharCriacao(boolean falhar) {
        this.falharCriacao = falhar;
    }

    public void permitirSimulacao(boolean permitido) {
        this.simulacaoPermitida = permitido;
    }

    @Override
    public boolean permiteSimulacao() {
        return simulacaoPermitida;
    }

    /** Simula um estorno feito direto no Mercado Pago (fora do Billing). */
    public void marcarComoEstornadoNoGateway(String orderId) {
        reembolsados.add(orderId);
    }

    public void marcarComoRecusado(String orderId) {
        situacoes.put(orderId, new String[]{"failed", "rejected"});
    }

    public void marcarComoExpirado(String orderId) {
        situacoes.put(orderId, new String[]{"expired", "expired"});
    }

    public void marcarComoEmAnalise(String orderId) {
        situacoes.put(orderId, new String[]{"processing", "in_review"});
    }

    public void marcarComoPago(String orderId) {
        pagos.add(orderId);
    }
}
