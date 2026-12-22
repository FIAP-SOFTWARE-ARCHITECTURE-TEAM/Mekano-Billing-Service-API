package com.fiap.mekano.billing.infrastructure.mercadopago;

import com.fiap.mekano.billing.domain.exception.MercadoPagoException;
import com.fiap.mekano.billing.domain.gateway.CriarPedidoQrCommand;
import com.fiap.mekano.billing.domain.gateway.PedidoMercadoPago;
import com.fiap.mekano.billing.domain.port.out.MercadoPagoGatewayPort;
import com.fiap.mekano.billing.infrastructure.mercadopago.client.MercadoPagoOrdersRestClient;
import com.fiap.mekano.billing.infrastructure.mercadopago.client.MercadoPagoPosRestClient;
import com.fiap.mekano.billing.infrastructure.mercadopago.dto.MercadoPagoOrderRequest;
import com.fiap.mekano.billing.infrastructure.mercadopago.dto.MercadoPagoOrderResponse;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

public class MercadoPagoGatewayAdapter implements MercadoPagoGatewayPort {

    private static final int TAMANHO_MAXIMO_DESCRICAO_GATEWAY = 150;

    private final MercadoPagoOrdersRestClient ordersClient;
    private final MercadoPagoPosRestClient posClient;
    private final MercadoPagoConfig config;

    public MercadoPagoGatewayAdapter(MercadoPagoOrdersRestClient ordersClient,
                                     MercadoPagoPosRestClient posClient,
                                     MercadoPagoConfig config) {
        this.ordersClient = ordersClient;
        this.posClient = posClient;
        this.config = config;
    }

    @Override
    public PedidoMercadoPago criarPedidoQr(CriarPedidoQrCommand command) {
        String externalPosId = config.externalPosId()
                .filter(valor -> !valor.isBlank())
                .orElseThrow(() -> new MercadoPagoException(
                        "MERCADO_PAGO_EXTERNAL_POS_ID não configurado; o POS deve existir na conta do Mercado Pago"));
        MercadoPagoOrderRequest request = new MercadoPagoOrderRequest(
                "qr",
                command.valor().valor(),
                descricaoGateway(command.descricao()),
                command.externalReference(),
                formatarExpiracao(command.expiraEm()),
                new MercadoPagoOrderRequest.Config(
                        new MercadoPagoOrderRequest.Qr(externalPosId, "dynamic")),
                new MercadoPagoOrderRequest.Transactions(
                        List.of(new MercadoPagoOrderRequest.Payment(command.valor().valor()))));
        try {
            MercadoPagoOrderResponse response = ordersClient.criar(
                    autorizacao(), command.idempotencyKey(), request);
            return toPedidoMercadoPago(response);
        } catch (WebApplicationException | ProcessingException exception) {
            throw falha("criar pedido", exception);
        }
    }

    @Override
    public PedidoMercadoPago consultarPedido(String orderId) {
        try {
            return toPedidoMercadoPago(ordersClient.consultar(autorizacao(), orderId));
        } catch (WebApplicationException | ProcessingException exception) {
            throw falha("consultar pedido", exception);
        }
    }

    @Override
    public void cancelarPedido(String orderId) {
        try {
            ordersClient.cancelar(autorizacao(), orderId);
        } catch (WebApplicationException | ProcessingException exception) {
            throw falha("cancelar pedido", exception);
        }
    }

    @Override
    public void estornarPedido(String orderId) {
        try {
            ordersClient.estornar(autorizacao(), "MEKANO_REFUND_" + orderId, orderId);
        } catch (WebApplicationException | ProcessingException exception) {
            throw falha("estornar pedido", exception);
        }
    }

    @Override
    public Map<String, Object> listarPos(String externalId, String externalStoreId) {
        try {
            Map<String, Object> resposta = posClient.listarPos(
                    autorizacao(), filtrar(externalId), filtrar(externalStoreId));
            return resposta == null ? Map.of() : resposta;
        } catch (WebApplicationException | ProcessingException exception) {
            throw falha("listar POS", exception);
        }
    }

    @Override
    public Map<String, Object> listarLojas(String externalId) {
        String userId = config.userId()
                .filter(valor -> !valor.isBlank())
                .orElseThrow(() -> new MercadoPagoException("MERCADO_PAGO_USER_ID não configurado"));
        try {
            Map<String, Object> resposta = posClient.listarLojas(autorizacao(), userId, filtrar(externalId));
            return resposta == null ? Map.of() : resposta;
        } catch (WebApplicationException | ProcessingException exception) {
            throw falha("listar lojas", exception);
        }
    }

    @Override
    public boolean permiteSimulacao() {
        return config.permitirSimulacao();
    }

    private String filtrar(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }

    private String autorizacao() {
        String token = config.accessToken()
                .filter(valor -> !valor.isBlank())
                .orElseThrow(() -> new MercadoPagoException("MERCADO_PAGO_ACCESS_TOKEN não configurado"));
        return "Bearer " + token;
    }

    private PedidoMercadoPago toPedidoMercadoPago(MercadoPagoOrderResponse response) {
        if (response == null || response.id() == null || response.id().isBlank()) {
            throw new MercadoPagoException("resposta do Mercado Pago sem identificador do pedido");
        }
        String qrData = response.typeResponse() == null ? null : response.typeResponse().qrData();
        return new PedidoMercadoPago(response.id(), response.status(), response.statusDetail(), qrData);
    }

    private String descricaoGateway(String descricao) {
        if (descricao == null) {
            return null;
        }
        return descricao.length() > TAMANHO_MAXIMO_DESCRICAO_GATEWAY
                ? descricao.substring(0, TAMANHO_MAXIMO_DESCRICAO_GATEWAY)
                : descricao;
    }

    private String formatarExpiracao(LocalDateTime expiraEm) {
        long minutos = Duration.between(Instant.now(), expiraEm.toInstant(ZoneOffset.UTC)).toMinutes();
        return "PT" + Math.max(1, minutos) + "M";
    }

    private MercadoPagoException falha(String operacao, RuntimeException exception) {
        if (exception instanceof WebApplicationException webApplicationException
                && webApplicationException.getResponse() != null) {
            Response response = webApplicationException.getResponse();
            String detalhe = lerDetalhe(response);
            return new MercadoPagoException(
                    "falha ao " + operacao + " no Mercado Pago (HTTP " + response.getStatus() + ")"
                            + (detalhe.isBlank() ? "" : ": " + detalhe),
                    exception);
        }
        return new MercadoPagoException("falha ao " + operacao + " no Mercado Pago: " + exception.getMessage(),
                exception);
    }

    private String lerDetalhe(Response response) {
        try {
            if (response.hasEntity()) {
                String detalhe = response.readEntity(String.class);
                return detalhe == null ? "" : detalhe.strip();
            }
        } catch (RuntimeException ignored) {
            // detalhe indisponível
        }
        return "";
    }
}
