package com.fiap.mekano.billing.rest.security;

import com.fiap.mekano.billing.application.service.orcamento.OrcamentoService;
import com.fiap.mekano.billing.domain.exception.DomainException;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import java.util.UUID;

/**
 * Regra de dono do recurso (SECURITY.md §2.2, regra a): o token de cliente só acessa o que pertence ao
 * cliente do {@code sub}. Equipe e serviços não passam por esta restrição.
 */
@RequestScoped
public class AcessoCliente {

    private final ContextoSeguranca contexto;
    private final OrcamentoService orcamentoService;

    @Inject
    public AcessoCliente(ContextoSeguranca contexto, OrcamentoService orcamentoService) {
        this.contexto = contexto;
        this.orcamentoService = orcamentoService;
    }

    public void exigirDonoDoOrcamento(UUID orcamentoUuid) {
        if (contexto.identidade().somenteCliente()) {
            exigirDono(orcamentoService.buscar(orcamentoUuid).getClienteUuid());
        }
    }

    public void exigirDonoDaOrdemServico(UUID ordemServicoUuid) {
        if (contexto.identidade().somenteCliente()) {
            exigirDono(ordemServicoUuid == null ? null
                    : orcamentoService.clienteDaOrdemServico(ordemServicoUuid).orElse(null));
        }
    }

    private void exigirDono(UUID clienteDoRecurso) {
        if (clienteDoRecurso == null || !clienteDoRecurso.toString().equals(contexto.identidade().sub())) {
            throw new DomainException(403, "o recurso pertence a outro cliente");
        }
    }
}
