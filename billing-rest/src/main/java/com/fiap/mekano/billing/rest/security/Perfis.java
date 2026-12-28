package com.fiap.mekano.billing.rest.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Perfis (valores do claim {@code groups}) que podem chamar o endpoint (SECURITY.md §2.2, RN-046). O
 * administrador herda recepcionista, mecânico e almoxarife; {@link #SERVICO} casa qualquer
 * {@code service:<nome>}. Endpoint sem esta anotação (e sem {@link Publico}) é recusado: falha fechada.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface Perfis {

    String RECEPCIONISTA = "recepcionista";
    String MECANICO = "mecanico";
    String ALMOXARIFE = "almoxarife";
    String ADMINISTRADOR = "administrador";
    String CLIENTE = "cliente";
    String SERVICO = "service:*";

    String[] value();
}
