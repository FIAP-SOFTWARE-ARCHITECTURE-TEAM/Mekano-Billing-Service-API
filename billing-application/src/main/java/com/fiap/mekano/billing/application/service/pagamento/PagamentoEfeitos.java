package com.fiap.mekano.billing.application.service.pagamento;

import com.fiap.mekano.billing.application.service.aviso.AvisoWhatsappService;
import com.fiap.mekano.billing.application.service.aviso.MensagensAviso;
import com.fiap.mekano.billing.application.service.entrega.EntregaLiberadaService;
import com.fiap.mekano.billing.domain.event.EventoSaida;
import com.fiap.mekano.billing.domain.event.EventosBilling;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Efeitos de um pagamento no outbox e nos avisos (RN-022, RN-024, RN-026, RN-059): o Billing apura a
 * {@code entregaLiberada} e a OS apenas a aplica.
 */
@ApplicationScoped
public class PagamentoEfeitos {

    private final OrcamentoRepositoryPort orcamentoRepository;
    private final EventoSaidaPort outbox;
    private final EntregaLiberadaService entregaLiberadaService;
    private final AvisoWhatsappService avisos;
    private final Clock clock;

    @Inject
    public PagamentoEfeitos(OrcamentoRepositoryPort orcamentoRepository, EventoSaidaPort outbox,
                            EntregaLiberadaService entregaLiberadaService, AvisoWhatsappService avisos,
                            Clock clock) {
        this.orcamentoRepository = orcamentoRepository;
        this.outbox = outbox;
        this.entregaLiberadaService = entregaLiberadaService;
        this.avisos = avisos;
        this.clock = clock;
    }

    /** Chamar depois de gravar o pagamento, pois a apuração da entrega lê o estado já persistido. */
    public void confirmado(UUID orcamentoUuid, UUID ordemServicoUuidInformada, UUID pagamentoOuPedidoUuid,
                           Dinheiro valor, LocalDateTime pagoEm) {
        Optional<Orcamento> orcamento = orcamentoRepository.findByUuid(orcamentoUuid);
        UUID osUuid = orcamento.map(Orcamento::getOrdemServicoUuid).orElse(ordemServicoUuidInformada);
        if (osUuid == null) {
            Log.warnf("PagamentoConfirmado sem OS vinculada; evento não publicado. orcamentoUuid=%s", orcamentoUuid);
            return;
        }
        boolean liberada = entregaLiberadaService.entregaLiberada(osUuid);
        EventoSaida evento = EventosBilling.pagamentoConfirmado(
                orcamentoUuid, osUuid, pagamentoOuPedidoUuid, valor, pagoEm, liberada);
        outbox.registrar(evento);
        avisos.avisarCliente(evento.eventId(), MensagensAviso.PAGAMENTO_CONFIRMADO, osUuid,
                orcamento.map(Orcamento::getClienteUuid).orElse(null),
                MensagensAviso.pagamentoConfirmado(valor.valor(), liberada));
        Log.infof("PagamentoConfirmado registrado: orcamentoUuid=%s, entregaLiberada=%s", orcamentoUuid, liberada);
    }

    public void estornado(UUID orcamentoUuid, UUID ordemServicoUuidInformada, UUID pedidoUuid, Dinheiro valor) {
        UUID osUuid = orcamentoRepository.findByUuid(orcamentoUuid)
                .map(Orcamento::getOrdemServicoUuid).orElse(ordemServicoUuidInformada);
        if (osUuid == null) {
            return;
        }
        outbox.registrar(EventosBilling.pagamentoEstornado(
                orcamentoUuid, osUuid, pedidoUuid, valor, LocalDateTime.now(clock)));
        Log.infof("PagamentoEstornado registrado: orcamentoUuid=%s", orcamentoUuid);
    }

    /** OS cancelada com pagamento manual confirmado: avisa a recepção para estornar manualmente (RN-004, CR-010). */
    public void estornoManualPendente(UUID pagamentoUuid, UUID ordemServicoUuid) {
        UUID eventId = UUID.nameUUIDFromBytes((pagamentoUuid + ":estorno-manual").getBytes(StandardCharsets.UTF_8));
        avisos.avisarRecepcao(eventId, MensagensAviso.ESTORNO_MANUAL_PENDENTE, ordemServicoUuid,
                MensagensAviso.estornoManualPendente(ordemServicoUuid));
    }

    /** Pedido recusado ou expirado: a entrega segue bloqueada e a recepção é avisada (RN-024). */
    public void recusadoOuExpirado(UUID pedidoUuid, UUID ordemServicoUuid, String situacao) {
        if (ordemServicoUuid == null) {
            return;
        }
        UUID eventId = UUID.nameUUIDFromBytes((pedidoUuid + ":" + situacao).getBytes(StandardCharsets.UTF_8));
        avisos.avisarRecepcao(eventId, MensagensAviso.PAGAMENTO_RECUSADO_OU_EXPIRADO, ordemServicoUuid,
                MensagensAviso.pagamentoRecusadoOuExpirado(ordemServicoUuid));
    }
}
