package com.fiap.mekano.billing.application.service.pedidopagamento;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;

@ApplicationScoped
public class MercadoPagoWebhookService {

    private static final String PROPRIEDADE_SEGREDO = "mekano.mercado-pago.webhook-secret";

    private final PedidoPagamentoRepositoryPort pedidoRepository;
    private final PedidoPagamentoService pedidoPagamentoService;

    @Inject
    public MercadoPagoWebhookService(PedidoPagamentoRepositoryPort pedidoRepository,
                                     PedidoPagamentoService pedidoPagamentoService) {
        this.pedidoRepository = pedidoRepository;
        this.pedidoPagamentoService = pedidoPagamentoService;
    }

    /**
     * Processa uma notificação do Mercado Pago de forma idempotente.
     * Pedidos desconhecidos são reconhecidos com sucesso para evitar reentregas infinitas.
     */
    public void processar(String orderId, String signature, String requestId) {
        if (orderId == null || orderId.isBlank()) {
            Log.warn("Webhook do Mercado Pago recebido sem identificador de pedido; ignorado");
            return;
        }
        validarAssinatura(orderId.strip(), signature, requestId);

        Optional<PedidoPagamento> pedido = pedidoRepository.findByMercadoPagoOrderId(orderId.strip())
                .or(() -> pedidoRepository.findByExternalReference(orderId.strip()));
        if (pedido.isEmpty()) {
            Log.warnf("Webhook do Mercado Pago para pedido desconhecido: orderId=%s; ignorado", orderId);
            return;
        }
        Log.infof("Webhook do Mercado Pago recebido: pedidoUuid=%s, orderId=%s",
                pedido.get().getUuid(), orderId);
        pedidoPagamentoService.sincronizar(pedido.get().getUuid());
    }

    private void validarAssinatura(String orderId, String signature, String requestId) {
        String segredo = ConfigProvider.getConfig()
                .getOptionalValue(PROPRIEDADE_SEGREDO, String.class)
                .filter(valor -> !valor.isBlank())
                .orElse(null);
        if (segredo == null) {
            return;
        }
        if (signature == null || signature.isBlank()) {
            Log.warn("Webhook do Mercado Pago sem cabeçalho x-signature; validação ignorada");
            return;
        }

        String[] partes = signature.split(",");
        String timestamp = null;
        String assinaturaRecebida = null;
        for (String parte : partes) {
            String[] chaveValor = parte.trim().split("=", 2);
            if (chaveValor.length != 2) {
                continue;
            }
            if ("ts".equals(chaveValor[0])) {
                timestamp = chaveValor[1].trim();
            } else if ("v1".equals(chaveValor[0])) {
                assinaturaRecebida = chaveValor[1].trim();
            }
        }
        if (timestamp == null || assinaturaRecebida == null) {
            throw new DomainException(401, "assinatura do webhook inválida");
        }

        String manifesto = "id:" + orderId + ";request-id:"
                + (requestId == null ? "" : requestId) + ";ts:" + timestamp + ";";
        String esperada = hmacSha256(segredo, manifesto);
        if (!MessageDigest.isEqual(
                esperada.getBytes(StandardCharsets.UTF_8),
                assinaturaRecebida.toLowerCase().getBytes(StandardCharsets.UTF_8))) {
            throw new DomainException(401, "assinatura do webhook inválida");
        }
    }

    private String hmacSha256(String segredo, String conteudo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(segredo.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(conteudo.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("não foi possível validar a assinatura do webhook", exception);
        }
    }
}
