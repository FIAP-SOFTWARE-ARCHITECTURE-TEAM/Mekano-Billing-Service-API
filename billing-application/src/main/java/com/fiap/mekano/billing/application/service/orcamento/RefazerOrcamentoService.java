package com.fiap.mekano.billing.application.service.orcamento;

import com.fiap.mekano.billing.application.service.pagamento.CancelamentoPagamentosService;
import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.TipoOrcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Compensação da recusa de reserva de peça (RN-043; evento {@code RefazerOrcamentoSolicitado}, proposto).
 * Inicial: cancela o aprovado (e os pagamentos ainda não pagos dele) e gera outro, com 72 h recomeçando; adendo: volta a PENDENTE com o prazo
 * recomeçando. Não publica {@code OrcamentoReprovado} nem {@code OrcamentoExpirado}, para a OS não cancelar.
 * Deve rodar dentro da transação do chamador.
 */
@ApplicationScoped
public class RefazerOrcamentoService {

    private final OrcamentoRepositoryPort orcamentoRepository;
    private final CancelamentoPagamentosService cancelamentoPagamentos;
    private final OrcamentoNotificador notificador;
    private final Clock clock;

    @Inject
    public RefazerOrcamentoService(OrcamentoRepositoryPort orcamentoRepository,
                                   CancelamentoPagamentosService cancelamentoPagamentos,
                                   OrcamentoNotificador notificador, Clock clock) {
        this.orcamentoRepository = orcamentoRepository;
        this.cancelamentoPagamentos = cancelamentoPagamentos;
        this.notificador = notificador;
        this.clock = clock;
    }

    public void refazer(UUID eventId, UUID ordemServicoUuid, UUID orcamentoUuid, TipoOrcamento tipo) {
        Orcamento orcamento = orcamentoRepository.findByUuidForUpdate(orcamentoUuid)
                .orElseThrow(() -> new DomainException(404, "orçamento não encontrado: " + orcamentoUuid));
        if (!ordemServicoUuid.equals(orcamento.getOrdemServicoUuid()) || orcamento.getTipo() != tipo) {
            throw new DomainException(409, "orçamento não corresponde à OS e ao tipo informados");
        }
        LocalDateTime agora = LocalDateTime.now(clock);
        if (tipo == TipoOrcamento.INICIAL) {
            Orcamento novo = orcamento.cancelarESubstituir(agora);
            orcamentoRepository.save(orcamento);
            cancelamentoPagamentos.cancelarNaoPagos(orcamento.getUuid());
            Orcamento salvo = orcamentoRepository.save(novo);
            notificador.gerado(salvo, orcamento.getUuid());
            Log.infof("Orçamento refeito: anteriorUuid=%s, novoUuid=%s", orcamento.getUuid(), salvo.getUuid());
        } else {
            orcamento.devolverAPendente(agora);
            orcamentoRepository.save(orcamento);
            cancelamentoPagamentos.cancelarNaoPagos(orcamento.getUuid());
            notificador.reavisarGerado(orcamento, eventId);
            Log.infof("Adendo devolvido a pendente: adendoUuid=%s", orcamento.getUuid());
        }
    }
}
