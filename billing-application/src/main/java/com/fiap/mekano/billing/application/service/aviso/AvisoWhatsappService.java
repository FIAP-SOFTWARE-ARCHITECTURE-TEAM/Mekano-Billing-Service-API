package com.fiap.mekano.billing.application.service.aviso;

import com.fiap.mekano.billing.domain.model.AvisoWhatsapp;
import com.fiap.mekano.billing.domain.model.DestinatarioAviso;
import com.fiap.mekano.billing.domain.port.out.AlertaFalhaPort;
import com.fiap.mekano.billing.domain.port.out.AvisoWhatsappRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.ClienteContatoPort;
import com.fiap.mekano.billing.domain.port.out.EvolutionApiPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Avisos por WhatsApp pela Evolution API (RN-028, RN-024, RN-061). O aviso é registrado na transação do
 * fato de negócio e enviado por um job; a falha de envio nunca desfaz o fato (reenvio em 1, 5 e 15 min).
 * O telefone do cliente é consultado no Registry a cada tentativa e não é gravado nem logado.
 */
@ApplicationScoped
public class AvisoWhatsappService {

    private static final Pattern FORMATO_TELEFONE = Pattern.compile("^[0-9]{10,11}$");
    private static final String DDI_BRASIL = "55";

    private final AvisoWhatsappRepositoryPort repository;
    private final ClienteContatoPort clienteContato;
    private final EvolutionApiPort evolution;
    private final AlertaFalhaPort alerta;
    private final AvisoConfig config;
    private final Clock clock;

    @Inject
    public AvisoWhatsappService(AvisoWhatsappRepositoryPort repository, ClienteContatoPort clienteContato,
                                EvolutionApiPort evolution, AlertaFalhaPort alerta, AvisoConfig config,
                                Clock clock) {
        this.repository = repository;
        this.clienteContato = clienteContato;
        this.evolution = evolution;
        this.alerta = alerta;
        this.config = config;
        this.clock = clock;
    }

    /** Registra o aviso ao cliente; idempotente por (eventId, destinatário). Sem cliente, não avisa. */
    public void avisarCliente(UUID eventId, String tipoAviso, UUID ordemServicoUuid, UUID clienteUuid,
                              String texto) {
        if (clienteUuid == null || ordemServicoUuid == null) {
            Log.warnf("Aviso ao cliente ignorado: sem clienteUuid ou OS. tipoAviso=%s", tipoAviso);
            return;
        }
        registrar(eventId, tipoAviso, ordemServicoUuid, clienteUuid, DestinatarioAviso.CLIENTE, texto);
    }

    public void avisarRecepcao(UUID eventId, String tipoAviso, UUID ordemServicoUuid, String texto) {
        registrar(eventId, tipoAviso, ordemServicoUuid, null, DestinatarioAviso.RECEPCAO, texto);
    }

    private void registrar(UUID eventId, String tipoAviso, UUID ordemServicoUuid, UUID clienteUuid,
                           DestinatarioAviso destinatario, String texto) {
        if (repository.findByEventIdAndDestinatario(eventId, destinatario).isPresent()) {
            Log.infof("Aviso já registrado: eventId=%s, destinatario=%s", eventId, destinatario);
            return;
        }
        repository.save(AvisoWhatsapp.criar(eventId, tipoAviso, ordemServicoUuid, clienteUuid, destinatario,
                texto, LocalDateTime.now(clock)));
    }

    /** Job: envia os avisos PENDENTE e reenvia os FALHA vencidos. Devolve quantos foram tratados. */
    @Transactional
    public int processarAvisos() {
        var avisos = repository.findParaEnvioForUpdate(LocalDateTime.now(clock), config.loteMaximo());
        avisos.forEach(this::tentarEnviar);
        return avisos.size();
    }

    private void tentarEnviar(AvisoWhatsapp aviso) {
        LocalDateTime agora = LocalDateTime.now(clock);
        try {
            String numero = resolverNumero(aviso);
            evolution.enviarTexto(DDI_BRASIL + numero, aviso.getTexto());
            aviso.marcarEnviado(agora);
            Log.infof("Aviso enviado: avisoUuid=%s, tipoAviso=%s", aviso.getUuid(), aviso.getTipoAviso());
        } catch (RuntimeException exception) {
            boolean definitiva = aviso.registrarFalha(exception.getClass().getSimpleName() + ": "
                    + semNumeros(exception.getMessage()), agora, config.intervalosReenvio());
            Log.warnf("Falha ao enviar aviso: avisoUuid=%s, tipoAviso=%s, status=%s, tentativas=%d",
                    aviso.getUuid(), aviso.getTipoAviso(), aviso.getStatus(), aviso.getTentativas());
            if (definitiva) {
                Log.errorf("Aviso com falha definitiva: avisoUuid=%s, tipoAviso=%s",
                        aviso.getUuid(), aviso.getTipoAviso());
                alerta.falhaDefinitivaAviso(aviso.getTipoAviso());
            }
        }
        repository.save(aviso);
    }

    private String resolverNumero(AvisoWhatsapp aviso) {
        String numero = aviso.getDestinatario() == DestinatarioAviso.RECEPCAO
                ? config.numeroRecepcao().orElseThrow(
                        () -> new IllegalStateException("número da recepção não configurado"))
                : clienteContato.buscarTelefone(aviso.getClienteUuid()).orElseThrow(
                        () -> new IllegalStateException("cliente sem telefone no Registry"));
        if (!FORMATO_TELEFONE.matcher(numero).matches()) {
            throw new IllegalStateException("telefone fora do formato de 10 ou 11 dígitos");
        }
        return numero;
    }

    /** Remove sequências de dígitos longas para que o telefone nunca vá ao registro (RN-061). */
    private static String semNumeros(String mensagem) {
        return mensagem == null ? "" : mensagem.replaceAll("[0-9]{8,}", "***");
    }
}
