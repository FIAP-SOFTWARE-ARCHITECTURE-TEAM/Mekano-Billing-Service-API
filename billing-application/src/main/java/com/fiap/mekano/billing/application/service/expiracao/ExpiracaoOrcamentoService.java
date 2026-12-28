package com.fiap.mekano.billing.application.service.expiracao;

import com.fiap.mekano.billing.application.service.orcamento.OrcamentoNotificador;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Job de expiração (RN-017, RN-059): muda para EXPIRADO os orçamentos PENDENTE com prazo vencido e grava
 * {@code OrcamentoExpirado} no outbox (inicial: a OS é cancelada; adendo: a OS retira os itens).
 */
@ApplicationScoped
public class ExpiracaoOrcamentoService {

    static final int LOTE_MAXIMO = 100;

    private final OrcamentoRepositoryPort orcamentoRepository;
    private final OrcamentoNotificador notificador;
    private final Clock clock;

    @Inject
    public ExpiracaoOrcamentoService(OrcamentoRepositoryPort orcamentoRepository,
                                     OrcamentoNotificador notificador, Clock clock) {
        this.orcamentoRepository = orcamentoRepository;
        this.notificador = notificador;
        this.clock = clock;
    }

    @Transactional
    public int expirarVencidos() {
        LocalDateTime agora = LocalDateTime.now(clock);
        List<Orcamento> vencidos = orcamentoRepository.findPendentesVencidosForUpdate(agora, LOTE_MAXIMO);
        for (Orcamento orcamento : vencidos) {
            orcamento.expirar(agora);
            Orcamento salvo = orcamentoRepository.save(orcamento);
            notificador.expirado(salvo);
            Log.infof("Orçamento expirado: orcamentoUuid=%s, tipo=%s", salvo.getUuid(), salvo.getTipo());
        }
        return vencidos.size();
    }
}
