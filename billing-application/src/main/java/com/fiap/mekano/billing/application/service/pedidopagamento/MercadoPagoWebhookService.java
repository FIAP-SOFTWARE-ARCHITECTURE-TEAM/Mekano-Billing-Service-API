package com.fiap.mekano.billing.application.service.pedidopagamento;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

@ApplicationScoped
public class MercadoPagoWebhookService {

    /** Acima deste valor o {@code ts} está em milissegundos (formato do Mercado Pago); abaixo, em segundos. */
    private static final long LIMITE_TS_EM_SEGUNDOS = 100_000_000_000L;

    private final PedidoPagamentoRepositoryPort pedidoRepository;
    private final PedidoPagamentoService pedidoPagamentoService;
    private final MercadoPagoWebhookConfig config;
    private final Clock clock;

    @Inject
    public MercadoPagoWebhookService(PedidoPagamentoRepositoryPort pedidoRepository,
                                     PedidoPagamentoService pedidoPagamentoService,
                                     MercadoPagoWebhookConfig config, Clock clock) {
        this.pedidoRepository = pedidoRepository;
        this.pedidoPagamentoService = pedidoPagamentoService;
        this.config = config;
        this.clock = clock;
    }

    /**
     * Processa uma notificação do Mercado Pago de forma idempotente.
     * Pedidos desconhecidos são reconhecidos com sucesso para evitar reentregas infinitas. Sem o
     * identificador do pedido não há manifesto para conferir a assinatura: a notificação é recusada com 401
     * antes de qualquer validação, e nunca confirmada com 200 (RN-027).
     */
    public void processar(String orderId, String signature, String requestId) {
        if (orderId == null || orderId.isBlank()) {
            Log.warn("Webhook do Mercado Pago recebido sem identificador de pedido; recusado");
            throw new DomainException(401, "assinatura do webhook inválida ou ausente");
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

    /**
     * Primeira barreira, antes de ler o corpo: segredo configurado, cabeçalho {@code x-signature} presente e bem
     * formado e {@code ts} dentro da janela. Requisição sem isso é recusada com 401 sem que o corpo (não
     * autenticado) seja interpretado; a conferência do HMAC, que precisa do id do pedido, vem depois (RN-027).
     */
    public void exigirCabecalhoDeAssinatura(String signature) {
        exigirSegredo();
        lerAssinatura(signature);
    }

    private String exigirSegredo() {
        String segredo = config.webhookSecret()
                .filter(valor -> !valor.isBlank())
                .orElse(null);
        // RN-027: a assinatura é obrigatória. Sem segredo configurado a validação falha fechada (ERR-076).
        if (segredo == null) {
            Log.error("Webhook do Mercado Pago recusado: MERCADO_PAGO_WEBHOOK_SECRET não configurado");
            throw new DomainException(401, "assinatura do webhook inválida ou ausente");
        }
        return segredo;
    }

    private void validarAssinatura(String orderId, String signature, String requestId) {
        String segredo = exigirSegredo();
        String[] assinatura = lerAssinatura(signature);
        String timestamp = assinatura[0];
        String assinaturaRecebida = assinatura[1];

        String manifesto = "id:" + orderId + ";request-id:"
                + (requestId == null ? "" : requestId) + ";ts:" + timestamp + ";";
        String esperada = hmacSha256(segredo, manifesto);
        if (!MessageDigest.isEqual(
                esperada.getBytes(StandardCharsets.UTF_8),
                assinaturaRecebida.toLowerCase().getBytes(StandardCharsets.UTF_8))) {
            throw new DomainException(401, "assinatura do webhook inválida");
        }
    }

    /** Devolve {@code [ts, v1]} do cabeçalho, recusando ausente, malformado ou com {@code ts} fora da janela. */
    private String[] lerAssinatura(String signature) {
        if (signature == null || signature.isBlank()) {
            Log.warn("Webhook do Mercado Pago sem cabeçalho x-signature; recusado");
            throw new DomainException(401, "assinatura do webhook inválida ou ausente");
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
        exigirDentroDaJanela(timestamp);
        return new String[]{timestamp, assinaturaRecebida};
    }

    /** Recusa assinatura com {@code ts} fora da janela de tolerância (reenvio de captura antiga, replay). */
    private void exigirDentroDaJanela(String timestamp) {
        Instant emitida;
        try {
            long valor = Long.parseLong(timestamp);
            emitida = valor >= LIMITE_TS_EM_SEGUNDOS ? Instant.ofEpochMilli(valor) : Instant.ofEpochSecond(valor);
        } catch (NumberFormatException | java.time.DateTimeException exception) {
            throw new DomainException(401, "assinatura do webhook inválida");
        }
        Duration diferenca = Duration.between(emitida, clock.instant()).abs();
        if (diferenca.compareTo(config.webhookTolerancia()) > 0) {
            Log.warnf("Webhook do Mercado Pago com ts fora da janela de tolerância: diferenca=%s", diferenca);
            throw new DomainException(401, "assinatura do webhook fora da janela de tolerância");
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
