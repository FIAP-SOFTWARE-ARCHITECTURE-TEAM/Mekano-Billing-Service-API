package com.fiap.mekano.billing.infrastructure.repository;

import com.fiap.mekano.billing.domain.event.EventosBilling;
import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.model.AvisoWhatsapp;
import com.fiap.mekano.billing.domain.model.DestinatarioAviso;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.StatusAviso;
import com.fiap.mekano.billing.domain.model.StatusOrcamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.model.TipoItem;
import com.fiap.mekano.billing.domain.model.TipoOrcamento;
import com.fiap.mekano.billing.domain.port.out.AvisoWhatsappRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.EventoSaidaPort;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort;
import com.fiap.mekano.billing.domain.port.out.OutboxRelayPort.EventoPendente;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.ProcessedEventPort;
import com.fiap.mekano.billing.domain.valueobject.Dinheiro;
import com.fiap.mekano.billing.domain.valueobject.Quantidade;
import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class BillingPersistenceIntegrationTest {

    private static final LocalDateTime AGORA = LocalDateTime.of(2026, 12, 20, 12, 0);

    @Inject
    OrcamentoRepositoryPort orcamentoRepository;

    @Inject
    PagamentoRepositoryPort pagamentoRepository;

    @Inject
    PedidoPagamentoRepositoryPort pedidoPagamentoRepository;

    @Inject
    EventoSaidaPort outboxPort;

    @Inject
    OutboxRelayPort outboxRelay;

    @Inject
    ProcessedEventPort processedEvents;

    @Inject
    AvisoWhatsappRepositoryPort avisoRepository;

    @Inject
    EntityManager entityManager;

    @Inject
    Flyway flyway;

    @Test
    void flywayAplicaAsOnzeMigrationsDoZero() {
        assertThat(flyway.info().applied()).hasSize(11);
        assertThat(entityManager.createNativeQuery("""
                select count(*) from information_schema.tables
                 where table_schema = 'public'
                   and table_name in ('orcamentos', 'itens_orcamento', 'pagamentos', 'outbox_events',
                                      'pedidos_pagamento', 'processed_events', 'avisos_whatsapp')
                """).getSingleResult()).isEqualTo(7L);
    }

    @Test
    @TestTransaction
    void mapeiaOrcamentoItensEVosEConsultaPorUuid() {
        UUID osUuid = UUID.randomUUID();
        Orcamento original = Orcamento.criar(
                "Manutenção preventiva",
                List.of(new ItemOrcamento("Óleo", new Quantidade(2), new Dinheiro(new BigDecimal("19.95")))),
                osUuid);
        orcamentoRepository.save(original);

        Orcamento carregado = orcamentoRepository.findByUuid(original.getUuid()).orElseThrow();

        assertThat(carregado.getUuid()).isEqualTo(original.getUuid());
        assertThat(carregado.getOrdemServicoUuid()).isEqualTo(osUuid);
        assertThat(carregado.getItens()).containsExactlyElementsOf(original.getItens());
        assertThat(carregado.getValorTotal().valor()).isEqualByComparingTo("39.90");
    }

    @Test
    @TestTransaction
    void persisteValoresNoLimiteDeNumericDezenoveDois() {
        Dinheiro limite = new Dinheiro(new BigDecimal("99999999999999999.99"));
        Orcamento orcamento = Orcamento.criar(
                "Valor limite",
                List.of(new ItemOrcamento("Item limite", new Quantidade(1), limite)));
        orcamentoRepository.save(orcamento);

        assertThat(orcamentoRepository.findByUuid(orcamento.getUuid()).orElseThrow()
                .getValorTotal().valor()).isEqualByComparingTo(limite.valor());

        Pagamento pagamento = Pagamento.criar(orcamento.getUuid(), limite);
        pagamentoRepository.save(pagamento);
        assertThat(pagamentoRepository.findByUuid(pagamento.getUuid()).orElseThrow()
                .getValor().valor()).isEqualByComparingTo(limite.valor());
    }

    @Test
    @TestTransaction
    void constraintsRejeitamUuidDuplicado() {
        UUID uuid = UUID.randomUUID();
        entityManager.createNativeQuery("""
                insert into orcamentos (uuid, descricao, valor_total, status, criado_em)
                values (:uuid, 'Teste', 10.00, 'PENDENTE', current_timestamp)
                """).setParameter("uuid", uuid).executeUpdate();

        assertThatThrownBy(() -> entityManager.createNativeQuery("""
                insert into orcamentos (uuid, descricao, valor_total, status, criado_em)
                values (:uuid, 'Duplicado', 10.00, 'PENDENTE', current_timestamp)
                """).setParameter("uuid", uuid).executeUpdate())
                .isInstanceOf(PersistenceException.class);
    }

    @Test
    @TestTransaction
    void pagamentoPersisteConsultaEEventoOutboxComIdentidadeDoAgregado() {
        UUID osUuid = UUID.randomUUID();
        Orcamento orcamento = Orcamento.criar(
                "Troca de pastilhas", List.of(new ItemOrcamento(
                        "Pastilha", new Quantidade(1), new Dinheiro(new BigDecimal("250.00")))), osUuid);
        orcamento.aprovar();
        orcamentoRepository.save(orcamento);
        Pagamento iniciado = Pagamento.criar(orcamento.getUuid(), orcamento.getValorTotal());
        pagamentoRepository.save(iniciado);
        PagamentoConfirmadoEvent confirmacao = iniciado.confirmar("manual-ref-persistido");
        Pagamento confirmado = pagamentoRepository.save(iniciado);
        outboxPort.registrar(EventosBilling.pagamentoConfirmado(orcamento.getUuid(), osUuid, iniciado.getUuid(),
                confirmacao.valor(), AGORA, false));

        assertThat(pagamentoRepository.findByUuid(confirmado.getUuid()))
                .get()
                .satisfies(reloaded -> {
                    assertThat(reloaded.getStatus()).isEqualTo(StatusPagamento.CONFIRMADO);
                    assertThat(reloaded.getReferenciaExterna()).isEqualTo("manual-ref-persistido");
                });
        assertThat(pagamentoRepository.findByOrcamentoUuid(orcamento.getUuid()))
                .get()
                .extracting(Pagamento::getUuid)
                .isEqualTo(iniciado.getUuid());
        assertThat(entityManager.createNativeQuery("""
                select count(*) from outbox_events
                 where event_type = 'PagamentoConfirmado'
                   and aggregate_uuid = :uuid
                   and status = 'PENDING'
                """).setParameter("uuid", orcamento.getUuid()).getSingleResult()).isEqualTo(1L);
        assertThat(entityManager.createNativeQuery("""
                select payload ->> 'pedidoUuid' from outbox_events where aggregate_uuid = :uuid
                """).setParameter("uuid", orcamento.getUuid()).getSingleResult())
                .isEqualTo(iniciado.getUuid().toString());
        assertThat(entityManager.createNativeQuery("""
                select payload ->> 'entregaLiberada' from outbox_events where aggregate_uuid = :uuid
                """).setParameter("uuid", orcamento.getUuid()).getSingleResult()).isEqualTo("false");
    }

    @Test
    @TestTransaction
    void pedidoPagamentoPersisteConfirmaERegistraEventoComOrdemDeServico() {
        UUID ordemServicoUuid = UUID.randomUUID();
        Orcamento orcamento = Orcamento.criar(
                "Revisão completa",
                List.of(new ItemOrcamento("Serviço", new Quantidade(1),
                        new Dinheiro(new BigDecimal("150.00")))),
                ordemServicoUuid);
        orcamento.aprovar();
        orcamentoRepository.save(orcamento);

        PedidoPagamento pedido = PedidoPagamento.criar(
                orcamento.getUuid(), ordemServicoUuid, orcamento.getValorTotal(), orcamento.getDescricao());
        pedidoPagamentoRepository.save(pedido);
        pedido.marcarAguardandoPagamento("ORD-123", "000201QRDATA", "created");
        pedidoPagamentoRepository.save(pedido);

        PedidoPagamento carregado = pedidoPagamentoRepository.findByUuid(pedido.getUuid()).orElseThrow();
        assertThat(carregado.getStatus()).isEqualTo(StatusPedidoPagamento.AGUARDANDO_PAGAMENTO);
        assertThat(carregado.getQrData()).isEqualTo("000201QRDATA");
        assertThat(pedidoPagamentoRepository.findByOrdemServicoUuid(ordemServicoUuid)).hasSize(1);
        assertThat(pedidoPagamentoRepository.findByMercadoPagoOrderId("ORD-123")).isPresent();
        assertThat(pedidoPagamentoRepository.findByExternalReference(pedido.getExternalReference()))
                .isPresent();

        PagamentoConfirmadoEvent confirmacao = carregado.confirmarPagamento("accredited");
        pedidoPagamentoRepository.save(carregado);
        outboxPort.registrar(EventosBilling.pagamentoConfirmado(orcamento.getUuid(), ordemServicoUuid,
                pedido.getUuid(), confirmacao.valor(), AGORA, true));

        assertThat(pedidoPagamentoRepository.findByUuid(pedido.getUuid()).orElseThrow().getStatus())
                .isEqualTo(StatusPedidoPagamento.PAGO);
        assertThat(entityManager.createNativeQuery("""
                select payload ->> 'osUuid' from outbox_events where aggregate_uuid = :uuid
                """).setParameter("uuid", orcamento.getUuid()).getSingleResult())
                .isEqualTo(ordemServicoUuid.toString());
        assertThat(entityManager.createNativeQuery("""
                select (payload ->> 'valor')::numeric = 150.00 from outbox_events where aggregate_uuid = :uuid
                """).setParameter("uuid", orcamento.getUuid()).getSingleResult())
                .isEqualTo(true);
    }

    @Test
    @TestTransaction
    void persisteAdendoComOrigemTipoDeItemEMotivoDeReprovacao() {
        UUID osUuid = UUID.randomUUID();
        Orcamento inicial = Orcamento.criarInicial("Inicial", List.of(new ItemOrcamento("Serviço",
                new Quantidade(1), Dinheiro.de(new BigDecimal("100.00")))), osUuid, UUID.randomUUID(), AGORA);
        inicial.aprovar();
        orcamentoRepository.save(inicial);
        UUID peca = UUID.randomUUID();
        Orcamento adendo = Orcamento.emitirAdendo(inicial, "Adendo", List.of(new ItemOrcamento("Disco",
                new Quantidade(2), Dinheiro.de(new BigDecimal("75.50")), TipoItem.PECA, peca)), AGORA);
        orcamentoRepository.save(adendo);
        adendo.reprovar("Muito caro");
        orcamentoRepository.save(adendo);

        Orcamento carregado = orcamentoRepository.findByUuid(adendo.getUuid()).orElseThrow();

        assertThat(carregado.getTipo()).isEqualTo(TipoOrcamento.ADENDO);
        assertThat(carregado.getOrcamentoOrigemUuid()).isEqualTo(inicial.getUuid());
        assertThat(carregado.getClienteUuid()).isEqualTo(inicial.getClienteUuid());
        assertThat(carregado.getStatus()).isEqualTo(StatusOrcamento.REPROVADO);
        assertThat(carregado.getMotivoReprovacao()).isEqualTo("Muito caro");
        assertThat(carregado.getExpiraEm()).isEqualTo(AGORA.plusHours(72));
        assertThat(carregado.getItens().get(0).tipo()).isEqualTo(TipoItem.PECA);
        assertThat(carregado.getItens().get(0).referenciaUuid()).isEqualTo(peca);
        assertThat(orcamentoRepository.findByOrdemServicoUuid(osUuid)).hasSize(2);
    }

    @Test
    @TestTransaction
    void indiceUnicoImpedeDoisOrcamentosIniciaisVigentesParaAMesmaOs() {
        UUID osUuid = UUID.randomUUID();
        orcamentoRepository.save(inicialPendente(osUuid));
        assertThat(orcamentoRepository.findVigenteInicialPorOrdemServico(osUuid)).isPresent();

        assertThatThrownBy(() -> {
            orcamentoRepository.save(inicialPendente(osUuid));
            entityManager.flush();
        }).isInstanceOf(PersistenceException.class);
    }

    @Test
    @TestTransaction
    void orcamentoReprovadoLiberaONovoInicialDaMesmaOs() {
        UUID osUuid = UUID.randomUUID();
        Orcamento reprovado = inicialPendente(osUuid);
        orcamentoRepository.save(reprovado);
        reprovado.reprovar("Sem verba");
        orcamentoRepository.save(reprovado);
        entityManager.flush();

        assertThat(orcamentoRepository.findVigenteInicialPorOrdemServico(osUuid)).isEmpty();
        orcamentoRepository.save(inicialPendente(osUuid));
        entityManager.flush();
        assertThat(orcamentoRepository.findVigenteInicialPorOrdemServico(osUuid)).isPresent();
    }

    @Test
    @TestTransaction
    void cancelarESubstituirGravaOCanceladoAntesDoNovoGracasAFkAdiada() {
        UUID osUuid = UUID.randomUUID();
        Orcamento aprovado = inicialPendente(osUuid);
        aprovado.aprovar();
        orcamentoRepository.save(aprovado);
        entityManager.flush();

        Orcamento novo = aprovado.cancelarESubstituir(AGORA.plusHours(5));
        orcamentoRepository.save(aprovado);
        orcamentoRepository.save(novo);
        entityManager.flush();
        entityManager.createNativeQuery("SET CONSTRAINTS ALL IMMEDIATE").executeUpdate();

        assertThat(orcamentoRepository.findByUuid(aprovado.getUuid()).orElseThrow().getSubstituidoPorUuid())
                .isEqualTo(novo.getUuid());
        assertThat(orcamentoRepository.findVigenteInicialPorOrdemServico(osUuid).orElseThrow().getUuid())
                .isEqualTo(novo.getUuid());
    }

    @Test
    @TestTransaction
    void bancoRecusaValorUnitarioZeroNaInsercao() {
        Orcamento orcamento = inicialPendente(UUID.randomUUID());
        orcamentoRepository.save(orcamento);
        entityManager.flush();

        assertThatThrownBy(() -> entityManager.createNativeQuery("""
                insert into itens_orcamento (uuid, orcamento_id, descricao, quantidade, valor_unitario)
                select gen_random_uuid(), id, 'Zero', 1, 0 from orcamentos where uuid = :uuid
                """).setParameter("uuid", orcamento.getUuid()).executeUpdate())
                .isInstanceOf(PersistenceException.class);
    }

    @Test
    @TestTransaction
    void buscaPendentesVencidosEIgnoraOsDemais() {
        Orcamento vencido = Orcamento.criarInicial("Vencido", itens(), UUID.randomUUID(), UUID.randomUUID(),
                AGORA.minusHours(80));
        Orcamento vigente = Orcamento.criarInicial("Vigente", itens(), UUID.randomUUID(), UUID.randomUUID(), AGORA);
        Orcamento aprovadoVelho = Orcamento.criarInicial("Aprovado", itens(), UUID.randomUUID(), UUID.randomUUID(),
                AGORA.minusHours(90));
        aprovadoVelho.aprovar();
        orcamentoRepository.save(vencido);
        orcamentoRepository.save(vigente);
        orcamentoRepository.save(aprovadoVelho);

        List<Orcamento> encontrados = orcamentoRepository.findPendentesVencidosForUpdate(AGORA, 10);

        assertThat(encontrados).extracting(Orcamento::getUuid).contains(vencido.getUuid())
                .doesNotContain(vigente.getUuid(), aprovadoVelho.getUuid());
    }

    @Test
    @TestTransaction
    void outboxRelayPublicaEmOrdemMarcaPublicadoEEsgotaTentativas() {
        UUID osUuid = UUID.randomUUID();
        UUID orcamentoUuid = UUID.randomUUID();
        var evento = EventosBilling.pagamentoEstornado(orcamentoUuid, osUuid, UUID.randomUUID(),
                Dinheiro.de(BigDecimal.TEN), AGORA);
        outboxPort.registrar(evento);

        List<EventoPendente> pendentes = outboxRelay.buscarPendentesForUpdate(500);
        EventoPendente meu = pendentes.stream().filter(e -> e.eventId().equals(evento.eventId()))
                .findFirst().orElseThrow();
        assertThat(meu.osUuid()).isEqualTo(osUuid);
        assertThat(meu.eventType()).isEqualTo("PagamentoEstornado");
        assertThat(meu.envelopeJson()).contains(evento.eventId().toString()).contains("\"version\":\"1.0\"")
                .contains("\"occurredAt\":\"2026-12-20T12:00:00Z\"");
        assertThat(meu.proximaTentativaEm()).isNull();

        LocalDateTime proxima = AGORA.plusSeconds(10);
        assertThat(outboxRelay.registrarFalha(evento.eventId(), "erro 1", 2, proxima)).isFalse();
        assertThat(outboxRelay.buscarPendentesForUpdate(500).stream()
                .filter(e -> e.eventId().equals(evento.eventId())).findFirst().orElseThrow())
                .satisfies(e -> {
                    assertThat(e.tentativas()).isEqualTo(1);
                    assertThat(e.proximaTentativaEm()).isEqualTo(proxima);
                });
        assertThat(outboxRelay.registrarFalha(evento.eventId(), "erro 2", 2, proxima.plusSeconds(20))).isTrue();
        assertThat(outboxRelay.buscarPendentesForUpdate(500))
                .noneMatch(e -> e.eventId().equals(evento.eventId()));
        assertThat(entityManager.createNativeQuery(
                "select status from outbox_events where event_id = :id").setParameter("id", evento.eventId())
                .getSingleResult()).isEqualTo("FAILED");

        var outro = EventosBilling.pagamentoEstornado(orcamentoUuid, osUuid, UUID.randomUUID(),
                Dinheiro.de(BigDecimal.TEN), AGORA);
        outboxPort.registrar(outro);
        outboxRelay.marcarPublicado(outro.eventId());
        assertThat(entityManager.createNativeQuery(
                "select status from outbox_events where event_id = :id").setParameter("id", outro.eventId())
                .getSingleResult()).isEqualTo("PUBLISHED");
    }

    @org.eclipse.microprofile.config.inject.ConfigProperty(name = "quarkus.datasource.jdbc.url")
    String jdbcUrl;

    @org.eclipse.microprofile.config.inject.ConfigProperty(name = "quarkus.datasource.username")
    String jdbcUsuario;

    @org.eclipse.microprofile.config.inject.ConfigProperty(name = "quarkus.datasource.password")
    String jdbcSenha;

    @Test
    @TestTransaction
    void outboxRelayNaoLeEnquantoOutraReplicaSeguraOLockDoRelay() throws Exception {
        var evento = EventosBilling.pagamentoEstornado(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                Dinheiro.de(BigDecimal.TEN), AGORA);
        outboxPort.registrar(evento);

        // outra réplica = outra conexão física (JDBC puro, fora do JTA), segurando o lock do relay
        java.sql.Connection outraReplica = java.sql.DriverManager.getConnection(jdbcUrl, jdbcUsuario, jdbcSenha);
        outraReplica.setAutoCommit(false);
        try (var consulta = outraReplica.createStatement();
             var resultado = consulta.executeQuery("select pg_try_advisory_xact_lock("
                     + OutboxEventAdapter.CHAVE_LOCK_RELAY + ")")) {
            resultado.next();
            assertThat(resultado.getBoolean(1)).isTrue();
        }
        try {
            assertThat(outboxRelay.buscarPendentesForUpdate(500)).isEmpty();
        } finally {
            outraReplica.rollback();
            outraReplica.close();
        }

        assertThat(outboxRelay.buscarPendentesForUpdate(500))
                .anyMatch(e -> e.eventId().equals(evento.eventId()));
    }

    @Test
    @TestTransaction
    void processedEventsRegistraCadaEventIdUmaUnicaVez() {
        UUID eventId = UUID.randomUUID();

        assertThat(processedEvents.registrarSeNovo(eventId, "OSFinalizada")).isTrue();
        assertThat(processedEvents.registrarSeNovo(eventId, "OSFinalizada")).isFalse();
        assertThat(processedEvents.registrarSeNovo(UUID.randomUUID(), "OSFinalizada")).isTrue();
    }

    @Test
    @TestTransaction
    void avisosPersistemUmPorEventoEDestinatarioEListamSoOsDevidos() {
        UUID eventId = UUID.randomUUID();
        AvisoWhatsapp devido = AvisoWhatsapp.criar(eventId, "OrcamentoGerado", UUID.randomUUID(), UUID.randomUUID(),
                DestinatarioAviso.CLIENTE, "Mekano: olá", AGORA.minusMinutes(1));
        AvisoWhatsapp futuro = AvisoWhatsapp.criar(UUID.randomUUID(), "OrcamentoGerado", UUID.randomUUID(),
                UUID.randomUUID(), DestinatarioAviso.CLIENTE, "Mekano: depois", AGORA.plusMinutes(10));
        futuro.registrarFalha("falha", AGORA, List.of(java.time.Duration.ofMinutes(10)));
        avisoRepository.save(devido);
        avisoRepository.save(futuro);

        assertThat(avisoRepository.findByEventIdAndDestinatario(eventId, DestinatarioAviso.CLIENTE)).isPresent();
        assertThat(avisoRepository.findByEventIdAndDestinatario(eventId, DestinatarioAviso.RECEPCAO)).isEmpty();
        List<AvisoWhatsapp> devidos = avisoRepository.findParaEnvioForUpdate(AGORA, 500);
        assertThat(devidos).extracting(AvisoWhatsapp::getUuid).contains(devido.getUuid())
                .doesNotContain(futuro.getUuid());

        devido.marcarEnviado(AGORA);
        futuro.registrarFalha("falha", AGORA, List.of(java.time.Duration.ofMinutes(10)));
        avisoRepository.save(devido);
        assertThat(avisoRepository.findParaEnvioForUpdate(AGORA, 500))
                .extracting(AvisoWhatsapp::getUuid).doesNotContain(devido.getUuid());
        assertThat(avisoRepository.findByEventIdAndDestinatario(eventId, DestinatarioAviso.CLIENTE)
                .orElseThrow().getStatus()).isEqualTo(StatusAviso.ENVIADO);
    }

    private Orcamento inicialPendente(UUID osUuid) {
        return Orcamento.criarInicial("Inicial", itens(), osUuid, UUID.randomUUID(), AGORA);
    }

    private List<ItemOrcamento> itens() {
        return List.of(new ItemOrcamento("Serviço", new Quantidade(1), Dinheiro.de(new BigDecimal("100.00"))));
    }
}
