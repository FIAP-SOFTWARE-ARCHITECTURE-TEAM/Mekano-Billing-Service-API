package com.fiap.mekano.billing.application.service.aviso;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.UUID;

/** Textos dos avisos (propostos em API_CONTRACTS §6.6; sem dado pessoal do cliente). */
public final class MensagensAviso {

    public static final String ORCAMENTO_GERADO = "OrcamentoGerado";
    public static final String ORCAMENTO_APROVADO = "OrcamentoAprovado";
    public static final String ORCAMENTO_EXPIRADO = "OrcamentoExpirado";
    public static final String PAGAMENTO_CONFIRMADO = "PagamentoConfirmado";
    public static final String PAGAMENTO_RECUSADO_OU_EXPIRADO = "PagamentoRecusadoOuExpirado";
    public static final String ESTORNO_MANUAL_PENDENTE = "EstornoManualPendente";

    private MensagensAviso() {
    }

    public static String orcamentoGerado(BigDecimal valor) {
        return "Mekano: o orçamento da sua OS está pronto, no valor de " + moeda(valor)
                + ". Ele vale por 72 horas; aprove ou recuse para seguirmos.";
    }

    public static String orcamentoAprovado() {
        return "Mekano: recebemos a aprovação do orçamento da sua OS. Vamos seguir com o serviço.";
    }

    public static String orcamentoExpirado() {
        return "Mekano: o orçamento da sua OS expirou sem resposta em 72 horas e a OS foi cancelada. "
                + "Fale com a recepção se ainda quiser o serviço.";
    }

    public static String pagamentoConfirmado(BigDecimal valor, boolean entregaLiberada) {
        String base = "Mekano: pagamento de " + moeda(valor) + " confirmado. Obrigado!";
        return entregaLiberada ? base
                : base + " A entrega só é liberada com todos os orçamentos e adendos aprovados pagos.";
    }

    public static String pagamentoRecusadoOuExpirado(UUID ordemServicoUuid) {
        return "Mekano: o pagamento da OS " + ordemServicoUuid
                + " foi recusado ou expirou; a entrega segue bloqueada. Gere uma nova cobrança.";
    }

    public static String estornoManualPendente(UUID ordemServicoUuid) {
        return "Mekano: a OS " + ordemServicoUuid + " foi cancelada com pagamento manual já confirmado. "
                + "Faça o estorno manual ao cliente.";
    }

    private static String moeda(BigDecimal valor) {
        return NumberFormat.getCurrencyInstance(new Locale("pt", "BR")).format(valor).replace('\u00a0', ' ');
    }
}
