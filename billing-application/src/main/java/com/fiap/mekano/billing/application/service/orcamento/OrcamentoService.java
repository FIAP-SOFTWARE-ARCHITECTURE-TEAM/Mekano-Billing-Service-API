package com.fiap.mekano.billing.application.service.orcamento;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.OrdemServicoConsultaPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class OrcamentoService {

    private final OrcamentoRepositoryPort orcamentoRepository;
    private final OrdemServicoConsultaPort ordemServicoConsulta;
    private final OrcamentoNotificador notificador;
    private final Clock clock;

    @Inject
    public OrcamentoService(OrcamentoRepositoryPort orcamentoRepository,
                            OrdemServicoConsultaPort ordemServicoConsulta,
                            OrcamentoNotificador notificador, Clock clock) {
        this.orcamentoRepository = orcamentoRepository;
        this.ordemServicoConsulta = ordemServicoConsulta;
        this.notificador = notificador;
        this.clock = clock;
    }

    @Transactional
    public Orcamento criar(CreateOrcamentoCommand command) {
        UUID osUuid = command.ordemServicoUuid();
        UUID clienteUuid = null;
        if (osUuid != null) {
            clienteUuid = exigirOrdemServicoExistente(osUuid).clienteUuid();
            exigirSemOrcamentoVigente(osUuid);
        }
        Orcamento orcamento;
        try {
            orcamento = Orcamento.criarInicial(command.descricao(), command.itens(), osUuid, clienteUuid,
                    LocalDateTime.now(clock));
        } catch (DomainException exception) {
            Log.warnf("Criação de orçamento rejeitada: detalhe=%s", exception.getMessage());
            throw exception;
        }
        Orcamento salvo = orcamentoRepository.save(orcamento);
        notificador.gerado(salvo, null);
        Log.infof("Orçamento criado: orcamentoUuid=%s", salvo.getUuid());
        return salvo;
    }

    /** Emite o adendo a pedido do mecânico (RN-020, RN-059). */
    @Transactional
    public Orcamento emitirAdendo(UUID orcamentoOrigemUuid, String descricao, List<ItemOrcamento> itens) {
        Log.infof("Emitindo adendo: orcamentoOrigemUuid=%s", orcamentoOrigemUuid);
        Orcamento origem = orcamentoRepository.findByUuidForUpdate(orcamentoOrigemUuid)
                .orElseThrow(() -> naoEncontrado(orcamentoOrigemUuid));
        Orcamento adendo = Orcamento.emitirAdendo(origem, descricao, itens, LocalDateTime.now(clock));
        Orcamento salvo = orcamentoRepository.save(adendo);
        notificador.gerado(salvo, null);
        Log.infof("Adendo emitido: adendoUuid=%s, orcamentoOrigemUuid=%s", salvo.getUuid(), orcamentoOrigemUuid);
        return salvo;
    }

    /** Cliente da OS segundo os orçamentos dela (para a regra de dono do recurso, SECURITY.md §2.2). */
    public Optional<UUID> clienteDaOrdemServico(UUID osUuid) {
        return orcamentoRepository.findByOrdemServicoUuid(osUuid).stream()
                .map(Orcamento::getClienteUuid).filter(Objects::nonNull).findFirst();
    }

    public Orcamento buscar(UUID uuid) {
        return orcamentoRepository.findByUuid(uuid).orElseThrow(() -> naoEncontrado(uuid));
    }

    @Transactional
    public Orcamento aprovar(UUID uuid) {
        Log.infof("Aprovando orçamento: orcamentoUuid=%s", uuid);
        Orcamento orcamento = buscarParaAtualizacao(uuid);
        if (orcamento.getStatus() == StatusOrcamento.APROVADO) {
            Log.infof("Aprovação em replay (idempotente): orcamentoUuid=%s", uuid);
            return orcamento;
        }
        exigirNaoVencido(orcamento, uuid);
        try {
            orcamento.aprovar();
        } catch (DomainException exception) {
            Log.warnf("Aprovação rejeitada: orcamentoUuid=%s, detalhe=%s", uuid, exception.getMessage());
            throw exception;
        }
        Orcamento salvo = orcamentoRepository.save(orcamento);
        notificador.aprovado(salvo);
        Log.infof("Orçamento aprovado: orcamentoUuid=%s", salvo.getUuid());
        return salvo;
    }

    @Transactional
    public Orcamento reprovar(UUID uuid, String motivo) {
        Log.infof("Reprovando orçamento: orcamentoUuid=%s", uuid);
        Orcamento orcamento = buscarParaAtualizacao(uuid);
        if (orcamento.getStatus() == StatusOrcamento.REPROVADO) {
            Log.infof("Reprovação em replay (idempotente): orcamentoUuid=%s", uuid);
            return orcamento;
        }
        exigirNaoVencido(orcamento, uuid);
        try {
            orcamento.reprovar(motivo);
        } catch (DomainException exception) {
            Log.warnf("Reprovação rejeitada: orcamentoUuid=%s, detalhe=%s", uuid, exception.getMessage());
            throw exception;
        }
        Orcamento salvo = orcamentoRepository.save(orcamento);
        notificador.reprovado(salvo);
        Log.infof("Orçamento reprovado: orcamentoUuid=%s", salvo.getUuid());
        return salvo;
    }

    /** CR-010 (RN-016): o cliente do orçamento manual vem da OS, para o aviso por WhatsApp (RN-028). */
    private OrdemServicoConsultaPort.OrdemServicoConsultada exigirOrdemServicoExistente(UUID osUuid) {
        return ordemServicoConsulta.consultar(osUuid).orElseThrow(() -> {
            Log.warnf("Criação rejeitada: OS inexistente. ordemServicoUuid=%s", osUuid);
            return new DomainException(404, "a OS informada não existe: " + osUuid);
        });
    }

    private void exigirSemOrcamentoVigente(UUID osUuid) {
        if (orcamentoRepository.findVigenteInicialPorOrdemServico(osUuid).isPresent()) {
            Log.warnf("Criação rejeitada: OS já possui orçamento vigente. ordemServicoUuid=%s", osUuid);
            throw new DomainException(409, "a OS já possui orçamento vigente: " + osUuid);
        }
    }

    private Orcamento buscarParaAtualizacao(UUID uuid) {
        return orcamentoRepository.findByUuidForUpdate(uuid).orElseThrow(() -> naoEncontrado(uuid));
    }

    private DomainException naoEncontrado(UUID uuid) {
        Log.warnf("Orçamento não encontrado: orcamentoUuid=%s", uuid);
        return new DomainException(404, "orçamento não encontrado: " + uuid);
    }

    private void exigirNaoVencido(Orcamento orcamento, UUID uuid) {
        if (orcamento.estaVencido(LocalDateTime.now(clock))) {
            Log.warnf("Transição rejeitada: orcamentoUuid=%s, motivo=vencido", uuid);
            // ERR-056: orçamento vencido não pode ser aprovado nem reprovado (409, ADR-004)
            throw new DomainException(409, "orçamento vencido não pode ser aprovado ou reprovado");
        }
    }
}
