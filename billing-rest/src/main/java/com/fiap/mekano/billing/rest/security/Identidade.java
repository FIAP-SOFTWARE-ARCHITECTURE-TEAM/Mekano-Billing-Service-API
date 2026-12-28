package com.fiap.mekano.billing.rest.security;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Identidade extraída do JWT validado: {@code sub} e os perfis do claim {@code groups}. */
public record Identidade(String sub, String nome, List<String> groups) {

    private static final Set<String> HERDADOS_PELO_ADMINISTRADOR =
            Set.of(Perfis.RECEPCIONISTA, Perfis.MECANICO, Perfis.ALMOXARIFE);

    public Identidade {
        groups = groups == null ? List.of() : List.copyOf(groups);
    }

    /** Perfis efetivos: os do token mais os herdados pelo administrador (RN-046). */
    public Set<String> perfisEfetivos() {
        Set<String> perfis = new HashSet<>(groups);
        if (perfis.contains(Perfis.ADMINISTRADOR)) {
            perfis.addAll(HERDADOS_PELO_ADMINISTRADOR);
        }
        return perfis;
    }

    public boolean permite(String[] perfisPermitidos) {
        Set<String> efetivos = perfisEfetivos();
        for (String permitido : perfisPermitidos) {
            if (Perfis.SERVICO.equals(permitido)) {
                if (efetivos.stream().anyMatch(perfil -> perfil.startsWith("service:"))) {
                    return true;
                }
            } else if (efetivos.contains(permitido)) {
                return true;
            }
        }
        return false;
    }

    /** Token só de cliente: precisa ser dono do recurso (o {@code sub} é o UUID do cliente, SECURITY.md §1.1). */
    public boolean somenteCliente() {
        return groups.contains(Perfis.CLIENTE) && groups.stream()
                .noneMatch(perfil -> !Perfis.CLIENTE.equals(perfil));
    }
}
