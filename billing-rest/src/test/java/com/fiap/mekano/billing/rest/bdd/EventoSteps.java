package com.fiap.mekano.billing.rest.bdd;

import com.fasterxml.jackson.databind.JsonNode;
import com.fiap.mekano.billing.application.service.aviso.AvisoWhatsappService;
import com.fiap.mekano.billing.application.service.aviso.MensagensAviso;
import io.cucumber.java.pt.Então;
import jakarta.inject.Singleton;
import jakarta.inject.Inject;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Passos de verificação: resposta HTTP, eventos publicados para a OS e avisos por WhatsApp. */
@Singleton
public class EventoSteps {

    private static final Map<String, String> AVISOS = Map.of(
            "orçamento gerado", MensagensAviso.ORCAMENTO_GERADO,
            "orçamento aprovado", MensagensAviso.ORCAMENTO_APROVADO,
            "orçamento expirado", MensagensAviso.ORCAMENTO_EXPIRADO,
            "pagamento confirmado", MensagensAviso.PAGAMENTO_CONFIRMADO,
            "pagamento recusado ou expirado", MensagensAviso.PAGAMENTO_RECUSADO_OU_EXPIRADO,
            "estorno manual pendente", MensagensAviso.ESTORNO_MANUAL_PENDENTE);

    @Inject
    Mundo mundo;

    @Inject
    AvisoWhatsappService avisos;

    @Então("a resposta é {int}")
    public void resposta(int status) {
        assertThat(mundo.resposta.statusCode()).as(mundo.resposta.asString()).isEqualTo(status);
    }

    @Então("o evento {string} é publicado para a OS")
    public void publicado(String tipo) {
        assertThat(mundo.eventosPublicados(tipo)).isNotEmpty();
    }

    @Então("o evento {string} é publicado para a OS com o campo {string} igual a {string}")
    public void publicadoComCampo(String tipo, String campo, String valor) {
        ultimoComCampo(tipo, campo, valor);
    }

    @Então("o último evento {string} tem o campo {string} igual a {string}")
    public void ultimoComCampo(String tipo, String campo, String valor) {
        JsonNode no = ultimo(tipo).path(campo);
        if (no.isNumber()) {
            assertThat(no.decimalValue()).isEqualByComparingTo(valor);
        } else {
            assertThat(no.asText()).isEqualTo(valor);
        }
    }

    @Então("o evento {string} é publicado para a OS sem o campo {string}")
    public void publicadoSemCampo(String tipo, String campo) {
        assertThat(ultimo(tipo).has(campo)).isFalse();
    }

    @Então("o evento {string} é publicado com prazo de {int} horas")
    public void publicadoComPrazo(String tipo, int horas) {
        Instant expiraEm = Instant.parse(ultimo(tipo).path("expiraEm").asText());
        assertThat(Duration.between(Instant.now(), expiraEm))
                .isBetween(Duration.ofHours(horas).minusMinutes(2), Duration.ofHours(horas));
    }

    @Então("o evento {string} é publicado {int} vez(es)")
    public void publicadoVezes(String tipo, int vezes) {
        assertThat(mundo.eventosPublicados(tipo)).hasSize(vezes);
    }

    @Então("nenhum evento {string} é publicado")
    public void nenhum(String tipo) {
        assertThat(mundo.eventosPublicados(tipo)).isEmpty();
    }

    @Então("o {string} recebe por WhatsApp o aviso de {string}")
    public void aviso(String destinatario, String assunto) {
        String sql = "select status from avisos_whatsapp where ordem_servico_uuid = ? and destinatario = ? "
                + "and tipo_aviso = ?";
        String papel = "recepção".equals(destinatario) ? "RECEPCAO" : destinatario.toUpperCase(Locale.ROOT);
        int rodadas = 0;
        while (avisos.processarAvisos() > 0 && rodadas++ < 100) {
            // o job envia em lotes
        }
        assertThat(mundo.consultar(sql, mundo.ordemServico, papel, AVISOS.get(assunto)))
                .isNotEmpty().containsOnly("ENVIADO");
    }

    private JsonNode ultimo(String tipo) {
        List<JsonNode> eventos = mundo.eventosPublicados(tipo);
        assertThat(eventos).as("evento %s publicado", tipo).isNotEmpty();
        return eventos.get(eventos.size() - 1);
    }
}
