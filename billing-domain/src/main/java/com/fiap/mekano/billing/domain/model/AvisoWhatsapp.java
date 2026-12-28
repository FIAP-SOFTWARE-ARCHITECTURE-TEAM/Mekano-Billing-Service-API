package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.ValidacaoException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Registro de um aviso por WhatsApp (RN-028). Não guarda o telefone (RN-061) nem o texto: o destinatário
 * é resolvido a cada tentativa. Reenvios: até 3, após 1, 5 e 15 minutos (intervalos configuráveis).
 */
public final class AvisoWhatsapp {

    private static final int TAMANHO_MAXIMO_ERRO = 500;

    private final UUID uuid;
    private final UUID eventId;
    private final String tipoAviso;
    private final UUID ordemServicoUuid;
    private final UUID clienteUuid;
    private final DestinatarioAviso destinatario;
    private final String texto;
    private final LocalDateTime criadoEm;
    private StatusAviso status;
    private int tentativas;
    private String ultimoErro;
    private LocalDateTime proximaTentativaEm;
    private LocalDateTime enviadoEm;

    private AvisoWhatsapp(UUID uuid, UUID eventId, String tipoAviso, UUID ordemServicoUuid, UUID clienteUuid,
                          DestinatarioAviso destinatario, String texto, StatusAviso status, int tentativas,
                          String ultimoErro, LocalDateTime proximaTentativaEm, LocalDateTime criadoEm,
                          LocalDateTime enviadoEm) {
        if (uuid == null || eventId == null || tipoAviso == null || tipoAviso.isBlank()
                || ordemServicoUuid == null || texto == null || texto.isBlank() || destinatario == null || status == null || criadoEm == null) {
            throw new ValidacaoException("dados obrigatórios do aviso ausentes");
        }
        if (destinatario == DestinatarioAviso.CLIENTE && clienteUuid == null) {
            throw new ValidacaoException("aviso ao cliente exige clienteUuid");
        }
        if (tentativas < 0 || tentativas > 3) {
            throw new ValidacaoException("tentativas de reenvio devem estar entre 0 e 3");
        }
        this.uuid = uuid;
        this.eventId = eventId;
        this.tipoAviso = tipoAviso;
        this.ordemServicoUuid = ordemServicoUuid;
        this.clienteUuid = clienteUuid;
        this.destinatario = destinatario;
        this.texto = texto;
        this.status = status;
        this.tentativas = tentativas;
        this.ultimoErro = ultimoErro;
        this.proximaTentativaEm = proximaTentativaEm;
        this.criadoEm = criadoEm;
        this.enviadoEm = enviadoEm;
    }

    public static AvisoWhatsapp criar(UUID eventId, String tipoAviso, UUID ordemServicoUuid, UUID clienteUuid,
                                      DestinatarioAviso destinatario, String texto, LocalDateTime agora) {
        return new AvisoWhatsapp(UUID.randomUUID(), eventId, tipoAviso, ordemServicoUuid, clienteUuid,
                destinatario, texto, StatusAviso.PENDENTE, 0, null, null, agora, null);
    }

    public static AvisoWhatsapp reconstituir(UUID uuid, UUID eventId, String tipoAviso, UUID ordemServicoUuid,
                                             UUID clienteUuid, DestinatarioAviso destinatario,
                                             String texto, StatusAviso status, int tentativas,
                                             String ultimoErro, LocalDateTime proximaTentativaEm,
                                             LocalDateTime criadoEm, LocalDateTime enviadoEm) {
        return new AvisoWhatsapp(uuid, eventId, tipoAviso, ordemServicoUuid, clienteUuid, destinatario, texto, status,
                tentativas, ultimoErro, proximaTentativaEm, criadoEm, enviadoEm);
    }

    public void marcarEnviado(LocalDateTime agora) {
        exigirNaoTerminal();
        this.status = StatusAviso.ENVIADO;
        this.ultimoErro = null;
        this.proximaTentativaEm = null;
        this.enviadoEm = agora;
    }

    /**
     * Registra a falha. A falha do envio inicial agenda o 1º reenvio; a de cada reenvio conta uma
     * tentativa e agenda o seguinte, ou encerra em FALHA_DEFINITIVA após o último intervalo.
     *
     * @return {@code true} quando a falha passou a ser definitiva (gera alerta e métrica, RN-048)
     */
    public boolean registrarFalha(String erro, LocalDateTime agora, List<Duration> intervalos) {
        exigirNaoTerminal();
        if (intervalos == null || intervalos.isEmpty() || intervalos.size() > 3) {
            throw new ValidacaoException("intervalos de reenvio devem ter de 1 a 3 valores");
        }
        this.ultimoErro = limitar(erro);
        if (status != StatusAviso.PENDENTE) {
            this.tentativas++;
        }
        if (tentativas >= intervalos.size()) {
            this.status = StatusAviso.FALHA_DEFINITIVA;
            this.proximaTentativaEm = null;
            return true;
        }
        this.status = StatusAviso.FALHA;
        this.proximaTentativaEm = agora.plus(intervalos.get(tentativas));
        return false;
    }

    private void exigirNaoTerminal() {
        if (status == StatusAviso.ENVIADO || status == StatusAviso.FALHA_DEFINITIVA) {
            throw new DomainException(409, "aviso já finalizado com status " + status);
        }
    }

    private static String limitar(String erro) {
        String valor = erro == null || erro.isBlank() ? "falha no envio" : erro.strip();
        return valor.length() > TAMANHO_MAXIMO_ERRO ? valor.substring(0, TAMANHO_MAXIMO_ERRO) : valor;
    }

    public UUID getUuid() {
        return uuid;
    }

    public UUID getEventId() {
        return eventId;
    }

    public String getTipoAviso() {
        return tipoAviso;
    }

    public UUID getOrdemServicoUuid() {
        return ordemServicoUuid;
    }

    public UUID getClienteUuid() {
        return clienteUuid;
    }

    public DestinatarioAviso getDestinatario() {
        return destinatario;
    }

    public String getTexto() {
        return texto;
    }

    public StatusAviso getStatus() {
        return status;
    }

    public int getTentativas() {
        return tentativas;
    }

    public String getUltimoErro() {
        return ultimoErro;
    }

    public LocalDateTime getProximaTentativaEm() {
        return proximaTentativaEm;
    }

    public LocalDateTime getCriadoEm() {
        return criadoEm;
    }

    public LocalDateTime getEnviadoEm() {
        return enviadoEm;
    }
}
