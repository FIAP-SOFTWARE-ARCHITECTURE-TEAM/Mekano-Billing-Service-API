package com.fiap.mekano.billing.application.service.orcamento;

import com.fiap.mekano.billing.domain.exception.DomainException;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@ApplicationScoped
public class OrcamentoService {

    private final OrcamentoRepositoryPort orcamentoRepository;

    @Inject
    public OrcamentoService(OrcamentoRepositoryPort orcamentoRepository) {
        this.orcamentoRepository = orcamentoRepository;
    }

    @Transactional
    public Orcamento criar(CreateOrcamentoCommand command) {
        Log.info("Criando orçamento");
        Orcamento orcamento;
        try {
            orcamento = Orcamento.criar(
                    command.descricao(),
                    command.itens(),
                    command.ordemServicoUuid()
            );
        } catch (DomainException exception) {
            Log.warnf("Criação de orçamento rejeitada: detalhe=%s", exception.getMessage());
            throw exception;
        }
        Orcamento salvo = orcamentoRepository.save(orcamento);
        Log.infof("Orçamento criado: orcamentoUuid=%s", salvo.getUuid());
        return salvo;
    }

    public Orcamento buscar(UUID uuid) {
        return buscarObrigatorio(uuid);
    }

    @Transactional
    public Orcamento aprovar(UUID uuid) {
        Log.infof("Aprovando orçamento: orcamentoUuid=%s", uuid);
        Orcamento orcamento = buscarObrigatorio(uuid);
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
        Log.infof("Orçamento aprovado: orcamentoUuid=%s", salvo.getUuid());
        return salvo;
    }

    @Transactional
    public Orcamento reprovar(UUID uuid) {
        Log.infof("Reprovando orçamento: orcamentoUuid=%s", uuid);
        Orcamento orcamento = buscarObrigatorio(uuid);
        if (orcamento.getStatus() == StatusOrcamento.REPROVADO) {
            Log.infof("Reprovação em replay (idempotente): orcamentoUuid=%s", uuid);
            return orcamento;
        }
        exigirNaoVencido(orcamento, uuid);
        try {
            orcamento.reprovar();
        } catch (DomainException exception) {
            Log.warnf("Reprovação rejeitada: orcamentoUuid=%s, detalhe=%s", uuid, exception.getMessage());
            throw exception;
        }
        Orcamento salvo = orcamentoRepository.save(orcamento);
        Log.infof("Orçamento reprovado: orcamentoUuid=%s", salvo.getUuid());
        return salvo;
    }

    private Orcamento buscarObrigatorio(UUID uuid) {
        return orcamentoRepository.findByUuid(uuid)
                .orElseThrow(() -> {
                    Log.warnf("Orçamento não encontrado: orcamentoUuid=%s", uuid);
                    return new DomainException(404, "orçamento não encontrado: " + uuid);
                });
    }

    private void exigirNaoVencido(Orcamento orcamento, UUID uuid) {
        if (orcamento.estaVencido(LocalDateTime.now())) {
            Log.warnf("Transição rejeitada: orcamentoUuid=%s, motivo=vencido", uuid);
            throw new DomainException(422, "orçamento vencido não pode ser aprovado ou reprovado");
        }
    }
}
