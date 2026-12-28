package com.fiap.mekano.billing.domain.model;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.exception.EstadoInvalidoException;
import com.fiap.mekano.billing.domain.exception.ValidacaoException;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Pedido de pagamento criado no gateway do Mercado Pago usando QR Code dinâmico.
 * É um agregado distinto do fluxo manual de {@link Pagamento}, para não alterar
 * os contratos existentes de /pagamentos.
 */
public final class PedidoPagamento {

    public static final String TIPO = "qr";
    public static final String MODO = "dynamic";
    public static final String PREFIXO_REFERENCIA = "MEKANO_";

    private static final long VALIDADE_HORAS = 24;
    private static final int TAMANHO_MAXIMO_DESCRICAO = 255;
    private static final int TAMANHO_MAXIMO_ERRO = 500;

    private final UUID uuid;
    private final UUID orcamentoUuid;
    private final UUID ordemServicoUuid;
    private final Dinheiro valor;
    private final String descricao;
    private final String externalReference;
    private final String idempotencyKey;
    private final LocalDateTime criadoEm;
    private final LocalDateTime expiraEm;

    private StatusPedidoPagamento status;
    private String mercadoPagoOrderId;
    private String qrData;
    private String statusDetail;
    private String erroMensagem;
    private LocalDateTime atualizadoEm;
    private LocalDateTime pagoEm;
    private LocalDateTime ultimaSincronizacaoEm;

    private PedidoPagamento(UUID uuid, UUID orcamentoUuid, UUID ordemServicoUuid, Dinheiro valor,
                            String descricao, String externalReference, String idempotencyKey,
                            StatusPedidoPagamento status, String mercadoPagoOrderId, String qrData,
                            String statusDetail, String erroMensagem, LocalDateTime criadoEm,
                            LocalDateTime atualizadoEm, LocalDateTime pagoEm, LocalDateTime expiraEm,
                            LocalDateTime ultimaSincronizacaoEm) {
        if (uuid == null || orcamentoUuid == null || valor == null || status == null || criadoEm == null) {
            throw new ValidacaoException("identificadores, valor, status e data de criação são obrigatórios");
        }
        if (valor.ehZero()) {
            throw new ValidacaoException("valor do pedido de pagamento deve ser maior que zero");
        }
        this.uuid = uuid;
        this.orcamentoUuid = orcamentoUuid;
        this.ordemServicoUuid = ordemServicoUuid;
        this.valor = valor;
        this.descricao = validarDescricao(descricao);
        this.externalReference = validarReferencia(externalReference);
        this.idempotencyKey = validarChaveIdempotencia(idempotencyKey);
        this.status = status;
        this.mercadoPagoOrderId = normalizarOpcional(mercadoPagoOrderId);
        this.qrData = normalizarOpcional(qrData);
        this.statusDetail = normalizarOpcional(statusDetail);
        this.erroMensagem = normalizarOpcional(erroMensagem);
        this.criadoEm = criadoEm;
        this.atualizadoEm = atualizadoEm == null ? criadoEm : atualizadoEm;
        this.pagoEm = pagoEm;
        this.expiraEm = expiraEm;
        this.ultimaSincronizacaoEm = ultimaSincronizacaoEm;
        validarEstado();
    }

    public static PedidoPagamento criar(UUID orcamentoUuid, UUID ordemServicoUuid, Dinheiro valor,
                                        String descricao) {
        UUID uuid = UUID.randomUUID();
        LocalDateTime agora = LocalDateTime.now(ZoneOffset.UTC);
        String referencia = PREFIXO_REFERENCIA + uuid;
        return new PedidoPagamento(
                uuid,
                orcamentoUuid,
                ordemServicoUuid,
                valor,
                descricao,
                referencia,
                referencia,
                StatusPedidoPagamento.PENDENTE,
                null,
                null,
                null,
                null,
                agora,
                agora,
                null,
                agora.plusHours(VALIDADE_HORAS),
                null
        );
    }

    public static PedidoPagamento reconstituir(UUID uuid, UUID orcamentoUuid, UUID ordemServicoUuid,
                                               Dinheiro valor, String descricao, String externalReference,
                                               String idempotencyKey, StatusPedidoPagamento status,
                                               String mercadoPagoOrderId, String qrData, String statusDetail,
                                               String erroMensagem, LocalDateTime criadoEm,
                                               LocalDateTime atualizadoEm, LocalDateTime pagoEm,
                                               LocalDateTime expiraEm, LocalDateTime ultimaSincronizacaoEm) {
        return new PedidoPagamento(uuid, orcamentoUuid, ordemServicoUuid, valor, descricao,
                externalReference, idempotencyKey, status, mercadoPagoOrderId, qrData, statusDetail,
                erroMensagem, criadoEm, atualizadoEm, pagoEm, expiraEm, ultimaSincronizacaoEm);
    }

    public void marcarAguardandoPagamento(String mercadoPagoOrderId, String qrData, String statusDetail) {
        if (status == StatusPedidoPagamento.AGUARDANDO_PAGAMENTO) {
            atualizarDadosGateway(mercadoPagoOrderId, qrData, statusDetail);
            return;
        }
        exigirProcessavel("marcar como aguardando pagamento");
        this.mercadoPagoOrderId = validarIdentificadorGateway(mercadoPagoOrderId);
        this.qrData = normalizarOpcional(qrData);
        this.statusDetail = normalizarOpcional(statusDetail);
        this.erroMensagem = null;
        this.status = StatusPedidoPagamento.AGUARDANDO_PAGAMENTO;
        atualizar();
    }

    public void marcarFalha(String mensagem) {
        if (status == StatusPedidoPagamento.FALHA) {
            this.erroMensagem = validarErro(mensagem);
            atualizar();
            return;
        }
        exigirProcessavel("marcar como falha");
        this.erroMensagem = validarErro(mensagem);
        this.status = StatusPedidoPagamento.FALHA;
        atualizar();
    }

    public void atualizarStatusGateway(String statusDetail) {
        this.statusDetail = normalizarOpcional(statusDetail);
        this.ultimaSincronizacaoEm = LocalDateTime.now(ZoneOffset.UTC);
        atualizar();
    }

    /**
     * Confirma o pagamento. Retorna {@code null} quando o pedido já estava pago,
     * para que o chamador não registre o evento de outbox novamente.
     */
    public PagamentoConfirmadoEvent confirmarPagamento(String statusDetail) {
        if (status == StatusPedidoPagamento.PAGO) {
            return null;
        }
        if (status != StatusPedidoPagamento.AGUARDANDO_PAGAMENTO) {
            throw new EstadoInvalidoException("não é possível confirmar pedido de pagamento com status " + status);
        }
        this.statusDetail = normalizarOpcional(statusDetail);
        this.pagoEm = LocalDateTime.now(ZoneOffset.UTC);
        this.ultimaSincronizacaoEm = this.pagoEm;
        this.erroMensagem = null;
        this.status = StatusPedidoPagamento.PAGO;
        atualizar();
        return new PagamentoConfirmadoEvent(
                uuid, orcamentoUuid, ordemServicoUuid, externalReference, valor, pagoEm);
    }

    public void marcarCancelado() {
        if (status == StatusPedidoPagamento.CANCELADO) {
            return;
        }
        if (!status.permiteRetentativa() && status != StatusPedidoPagamento.AGUARDANDO_PAGAMENTO) {
            throw new EstadoInvalidoException("não é possível cancelar pedido de pagamento com status " + status);
        }
        this.status = StatusPedidoPagamento.CANCELADO;
        atualizar();
    }

    public void marcarExpirado() {
        if (status == StatusPedidoPagamento.EXPIRADO) {
            return;
        }
        if (status != StatusPedidoPagamento.AGUARDANDO_PAGAMENTO) {
            throw new EstadoInvalidoException("não é possível expirar pedido de pagamento com status " + status);
        }
        this.status = StatusPedidoPagamento.EXPIRADO;
        atualizar();
    }

    public void marcarEstornado() {
        if (status == StatusPedidoPagamento.ESTORNADO) {
            return;
        }
        if (status != StatusPedidoPagamento.PAGO) {
            throw new EstadoInvalidoException("não é possível estornar pedido de pagamento com status " + status);
        }
        this.status = StatusPedidoPagamento.ESTORNADO;
        atualizar();
    }

    private void atualizarDadosGateway(String mercadoPagoOrderId, String qrData, String statusDetail) {
        this.mercadoPagoOrderId = validarIdentificadorGateway(mercadoPagoOrderId);
        // Em sincronizações, o gateway pode não devolver o QR novamente; nesse caso
        // preservamos o código já armazenado para não invalidar o QR exibido ao cliente.
        String qrNormalizado = normalizarOpcional(qrData);
        if (qrNormalizado != null) {
            this.qrData = qrNormalizado;
        }
        this.statusDetail = normalizarOpcional(statusDetail);
        this.erroMensagem = null;
        atualizar();
    }

    private void exigirProcessavel(String operacao) {
        if (!status.permiteRetentativa()) {
            throw new EstadoInvalidoException("não é possível " + operacao + " pedido de pagamento com status " + status);
        }
    }

    private void atualizar() {
        this.atualizadoEm = LocalDateTime.now(ZoneOffset.UTC);
    }

    private void validarEstado() {
        boolean exigeDadosDePagamento = status == StatusPedidoPagamento.PAGO
                || status == StatusPedidoPagamento.ESTORNADO;
        if (exigeDadosDePagamento) {
            if (mercadoPagoOrderId == null || pagoEm == null) {
                throw new ValidacaoException("pedido pago/estornado exige identificador do Mercado Pago "
                        + "e data de pagamento");
            }
        } else if (pagoEm != null) {
            throw new ValidacaoException("pedido não pago não pode possuir data de pagamento");
        }
    }

    private static String validarDescricao(String descricao) {
        if (descricao == null || descricao.isBlank()) {
            throw new ValidacaoException("descrição do pedido de pagamento é obrigatória");
        }
        String normalizada = descricao.strip();
        if (normalizada.length() > TAMANHO_MAXIMO_DESCRICAO) {
            normalizada = normalizada.substring(0, TAMANHO_MAXIMO_DESCRICAO);
        }
        return normalizada;
    }

    private static String validarReferencia(String referencia) {
        if (referencia == null || referencia.isBlank()) {
            throw new ValidacaoException("referência externa do pedido de pagamento é obrigatória");
        }
        String normalizada = referencia.strip();
        if (normalizada.length() > 64) {
            throw new ValidacaoException("referência externa do pedido de pagamento excede 64 caracteres");
        }
        return normalizada;
    }

    private static String validarChaveIdempotencia(String chave) {
        if (chave == null || chave.isBlank()) {
            throw new ValidacaoException("chave de idempotência do pedido de pagamento é obrigatória");
        }
        return chave.strip();
    }

    private static String validarIdentificadorGateway(String identificador) {
        if (identificador == null || identificador.isBlank()) {
            throw new ValidacaoException("identificador do pedido no Mercado Pago é obrigatório");
        }
        return identificador.strip();
    }

    private static String validarErro(String mensagem) {
        String normalizada = mensagem == null || mensagem.isBlank()
                ? "falha ao processar pedido no Mercado Pago"
                : mensagem.strip();
        return normalizada.length() > TAMANHO_MAXIMO_ERRO
                ? normalizada.substring(0, TAMANHO_MAXIMO_ERRO)
                : normalizada;
    }

    private static String normalizarOpcional(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }

    public UUID getUuid() {
        return uuid;
    }

    public UUID getOrcamentoUuid() {
        return orcamentoUuid;
    }

    public UUID getOrdemServicoUuid() {
        return ordemServicoUuid;
    }

    public Dinheiro getValor() {
        return valor;
    }

    public String getDescricao() {
        return descricao;
    }

    public String getExternalReference() {
        return externalReference;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public StatusPedidoPagamento getStatus() {
        return status;
    }

    public String getMercadoPagoOrderId() {
        return mercadoPagoOrderId;
    }

    public String getQrData() {
        return qrData;
    }

    public String getStatusDetail() {
        return statusDetail;
    }

    public String getErroMensagem() {
        return erroMensagem;
    }

    public LocalDateTime getCriadoEm() {
        return criadoEm;
    }

    public LocalDateTime getAtualizadoEm() {
        return atualizadoEm;
    }

    public LocalDateTime getPagoEm() {
        return pagoEm;
    }

    public LocalDateTime getExpiraEm() {
        return expiraEm;
    }

    public LocalDateTime getUltimaSincronizacaoEm() {
        return ultimaSincronizacaoEm;
    }

    public boolean podeTentarNovamente() {
        return status.permiteRetentativa();
    }
}
