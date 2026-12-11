package com.fiap.mekano.billing.infrastructure.repository;

import com.fiap.mekano.billing.domain.event.PagamentoConfirmadoEvent;
import com.fiap.mekano.billing.domain.model.ItemOrcamento;
import com.fiap.mekano.billing.domain.model.Orcamento;
import com.fiap.mekano.billing.domain.model.Pagamento;
import com.fiap.mekano.billing.domain.model.PedidoPagamento;
import com.fiap.mekano.billing.domain.model.StatusPagamento;
import com.fiap.mekano.billing.domain.model.StatusPedidoPagamento;
import com.fiap.mekano.billing.domain.port.out.OrcamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoConfirmadoOutboxPort;
import com.fiap.mekano.billing.domain.port.out.PagamentoRepositoryPort;
import com.fiap.mekano.billing.domain.port.out.PedidoPagamentoRepositoryPort;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class BillingPersistenceIntegrationTest {

    @Inject
    OrcamentoRepositoryPort orcamentoRepository;

    @Inject
    PagamentoRepositoryPort pagamentoRepository;

    @Inject
    PedidoPagamentoRepositoryPort pedidoPagamentoRepository;

    @Inject
    PagamentoConfirmadoOutboxPort outboxPort;

    @Inject
    EntityManager entityManager;

    @Inject
    Flyway flyway;

    @Test
    void flywayAplicaAsCincoMigrationsDoZero() {
        assertThat(flyway.info().applied()).hasSize(5);
        assertThat(entityManager.createNativeQuery("""
                select count(*) from information_schema.tables
                 where table_schema = 'public'
                   and table_name in ('orcamentos', 'itens_orcamento', 'pagamentos', 'outbox_events',
                                      'pedidos_pagamento')
                """).getSingleResult()).isEqualTo(5L);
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
        Orcamento orcamento = Orcamento.criar(
                "Troca de pastilhas", List.of(new ItemOrcamento(
                        "Pastilha", new Quantidade(1), new Dinheiro(new BigDecimal("250.00")))), null);
        orcamento.aprovar();
        orcamentoRepository.save(orcamento);
        Pagamento iniciado = Pagamento.criar(orcamento.getUuid(), orcamento.getValorTotal());
        pagamentoRepository.save(iniciado);
        PagamentoConfirmadoEvent evento = iniciado.confirmar("manual-ref-persistido");
        Pagamento confirmado = pagamentoRepository.save(iniciado);
        outboxPort.registrar(evento);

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
                 where event_type = 'PagamentoConfirmadoEvent'
                   and aggregate_uuid = :uuid
                   and status = 'PENDING'
                """).setParameter("uuid", iniciado.getUuid()).getSingleResult()).isEqualTo(1L);
        assertThat(entityManager.createNativeQuery("""
                select payload ->> 'pagamentoUuid' from outbox_events where aggregate_uuid = :uuid
                """).setParameter("uuid", iniciado.getUuid()).getSingleResult())
                .isEqualTo(iniciado.getUuid().toString());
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

        PagamentoConfirmadoEvent evento = carregado.confirmarPagamento("accredited");
        pedidoPagamentoRepository.save(carregado);
        outboxPort.registrar(evento);

        assertThat(pedidoPagamentoRepository.findByUuid(pedido.getUuid()).orElseThrow().getStatus())
                .isEqualTo(StatusPedidoPagamento.PAGO);
        assertThat(entityManager.createNativeQuery("""
                select payload ->> 'ordemServicoUuid' from outbox_events where aggregate_uuid = :uuid
                """).setParameter("uuid", pedido.getUuid()).getSingleResult())
                .isEqualTo(ordemServicoUuid.toString());
        assertThat(entityManager.createNativeQuery("""
                select (payload ->> 'valor')::numeric = 150.00 from outbox_events where aggregate_uuid = :uuid
                """).setParameter("uuid", pedido.getUuid()).getSingleResult())
                .isEqualTo(true);
    }
}
