package com.fiap.mekano.billing.application.service.evento;

import com.fiap.mekano.billing.domain.event.EventosBilling;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Publica {@code CobrancaFalhou} (nome proposto, RN-014) quando a cobrança automática de uma OS finalizada
 * não pôde ser gerada no gateway; a OS compensa voltando a EM_EXECUCAO (sem chamada direta, RN-049).
 */
@ApplicationScoped
public class CobrancaFalhaService {

    private final PedidoPagamentoRepositoryPort pedidoRepository;
    private final EventoSaidaPort outbox;
    private final Clock clock;

    @Inject
    public CobrancaFalhaService(PedidoPagamentoRepositoryPort pedidoRepository, EventoSaidaPort outbox,
                                Clock clock) {
        this.pedidoRepository = pedidoRepository;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public void verificar(UUID osUuid, List<UUID> pedidoUuids) {
        for (UUID pedidoUuid : pedidoUuids) {
            pedidoRepository.findByUuid(pedidoUuid)
                    .filter(pedido -> pedido.getStatus() == StatusPedidoPagamento.FALHA)
                    .ifPresent(pedido -> {
                        Log.warnf("Cobrança automática falhou: osUuid=%s, pedidoUuid=%s", osUuid, pedidoUuid);
                        outbox.registrar(EventosBilling.cobrancaFalhou(pedido.getOrcamentoUuid(), osUuid,
                                pedido.getErroMensagem(), 1, LocalDateTime.now(clock)));
                    });
        }
    }
}
