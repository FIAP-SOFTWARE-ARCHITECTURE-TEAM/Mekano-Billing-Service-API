# Ajustes necessários para integração com o Execution Service

**Serviço afetado:** `Mekano-Billing-Service-API`
**Origem:** `Mekano-Execution-Service-API` (Sprint 0)
**Status:** ajustes **documentados**, ainda **não implementados** neste repositório.

---

## 1. Contexto

O fluxo de execução da OS depende da aprovação do orçamento:

```text
Execution conclui o diagnóstico
  -> OS vai para AGUARDANDO_APROVACAO e publica DiagnosticoFinalizado
  -> Billing cria/atualiza o orçamento e coleta a aprovação do cliente
  -> Billing publica OrcamentoAprovado em os-inbound.fifo
  -> OS vai para AGUARDANDO_EXECUCAO
  -> Execution reenfileira a OS para reparo
```

Hoje o Billing **não publica nem consome eventos**:

- a tabela `outbox_events` existe, mas **não há dispatcher/relay**;
- `PagamentoConfirmadoEvent` é gravado com `event_type = 'PagamentoConfirmadoEvent'` (nome da
  classe), e não com o `eventType` esperado pelo OS (`PagamentoConfirmado`);
- não existem eventos de orçamento (`OrcamentoAprovado`, `OrcamentoReprovado`,
  `OrcamentoExpirado`);
- não há consumer de `DiagnosticoFinalizado`;
- `Orcamento#expirar` existe no domínio, mas **não há job/endpoint** que o acione;
- não há endpoint de listagem de orçamentos por OS, embora o repositório tenha
  `findByOrdemServicoUuid`.

Sem esses ajustes, a OS fica indefinidamente em `AGUARDANDO_APROVACAO` e o Execution não
avança para o reparo.

> **Nota:** o Execution **não chama** o Billing. Ele apenas observa o OS chegar a
> `AGUARDANDO_EXECUCAO`. O Billing continua dono de orçamento e pagamento.

---

## 2. Resumo dos ajustes

| # | Ajuste | Obrigatório | Impacto |
|---|---|---|---|
| B1 | Consumir `DiagnosticoFinalizado` (SQS FIFO) | **Sim** | Cria orçamento e destrava a aprovação |
| B2 | Publicar `OrcamentoAprovado`/`Reprovado`/`Expirado` (outbox + relay) | **Sim** | Destrava o reparo |
| B3 | Publicar `PagamentoConfirmado` com `eventType` correto | **Sim** | Libera a entrega no OS |
| B4 | Job de expiração de orçamento | **Sim** | Emite `OrcamentoExpirado` |
| B5 | Listagem de orçamentos por OS | Opcional | Consulta operacional |
| B6 | Mover o banco de `5435` para `5437` | Sim (infra local) | Conflito com o PostgreSQL do OS |
| B7 | Idempotência de consumo (`processed_events`) | **Sim** | Evita orçamento duplicado |

---

## 3. B1 — Consumir `DiagnosticoFinalizado`

### 3.1 Topologia

- Tópico SNS FIFO do OS: `os-events.fifo`
- Fila SQS FIFO do Billing: `billing-os-events.fifo`
- DLQ: `billing-os-events-dlq.fifo` (`maxReceiveCount=5`)
- Assinatura com filter policy: `eventType = ["DiagnosticoFinalizado"]`

O OS já publica `DiagnosticoFinalizado` com `MessageGroupId = osUuid` e
`MessageDeduplicationId = eventId`. O payload contém `osUuid`, `descricao` e `itens`
(`referenciaUuid`, `tipo`, `quantidade`).

### 3.2 Comportamento esperado

1. Verificar `processed_events` por `eventId`; se já processado, deletar e sair.
2. Localizar/criar o orçamento da OS (`status = PENDENTE`) com os itens recebidos.
3. Persistir itens com snapshot de descrição/valor quando aplicável.
4. Marcar `eventId` como processado **na mesma transação**.
5. Deletar a mensagem somente em sucesso.
6. Em erro, não deletar (redelivery → DLQ).

### 3.3 Cuidados

- O evento **não** traz preço; o Billing deve resolver o valor via catálogo/Registry ou
  receber os valores no próprio evento (avaliar evolução do contrato com o OS).
- Não criar novo orçamento se já existir um `PENDENTE` para a mesma OS.
- O consumo deve ser idempotente também por `osUuid` (um orçamento pendente por OS).

---

## 4. B2 — Publicar eventos de orçamento

### 4.1 Contratos

Destino: `os-inbound.fifo` (consumido pelo OS).
`MessageGroupId = osUuid`, `MessageDeduplicationId = eventId`.

```json
{
  "eventId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
  "eventType": "OrcamentoAprovado",
  "osUuid": "77777777-7777-7777-7777-777777777777",
  "orcamentoUuid": "cccccccc-cccc-cccc-cccc-cccccccccccc"
}
```

```json
{
  "eventId": "dddddddd-dddd-dddd-dddd-dddddddddddd",
  "eventType": "OrcamentoReprovado",
  "osUuid": "77777777-7777-7777-7777-777777777777",
  "orcamentoUuid": "cccccccc-cccc-cccc-cccc-cccccccccccc",
  "motivo": "Cliente recusou o valor"
}
```

```json
{
  "eventId": "eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee",
  "eventType": "OrcamentoExpirado",
  "osUuid": "77777777-7777-7777-7777-777777777777",
  "orcamentoUuid": "cccccccc-cccc-cccc-cccc-cccccccccccc",
  "motivo": "Prazo de aprovação expirado"
}
```

### 4.2 Implementação

1. Criar eventos de domínio (`OrcamentoAprovadoEvent`, `OrcamentoReprovadoEvent`,
   `OrcamentoExpiradoEvent`) com `eventId` gerado na transição.
2. Gravar no `outbox_events` **na mesma transação** da mudança de status do orçamento.
3. Usar `event_type` igual ao `eventType` do contrato (não o nome da classe).
4. Implementar um `OutboxRelayJob` (`@Scheduled`, ~5s, lote 20, até 10 tentativas):
   - lê `PENDING` por `created_at`;
   - publica em `os-inbound.fifo` com `MessageGroupId = osUuid` e
     `MessageDeduplicationId = eventId`;
   - marca `PUBLISHED` / incrementa `attempts` / `FAILED`.
5. Expor flags `mekano.events.relay-enabled` (default `false`) e `billing.events.outbound-queue-url`.

> **Atenção:** o OS trata `OrcamentoReprovado` e `OrcamentoExpirado` como cancelamento
> (`cancelarPorOrcamento`). O Billing não deve publicar esses eventos para OS já finalizadas.

---

## 5. B3 — Publicar `PagamentoConfirmado`

Hoje `OutboxEventEntityMapper` grava `event_type = 'PagamentoConfirmadoEvent'` e não há relay.
O OS espera `eventType = "PagamentoConfirmado"` com `osUuid`.

### Ajustes

1. Incluir `osUuid` no `PagamentoConfirmadoEvent` (hoje o evento carrega dados do pagamento;
   verificar se o `osUuid` está disponível no agregado `Pagamento`/`PedidoPagamento`; se não,
   propagar a partir do orçamento/pedido).
2. Gravar `event_type = "PagamentoConfirmado"`.
3. Enviar pelo mesmo `OutboxRelayJob` para `os-inbound.fifo` com
   `MessageGroupId = osUuid`.
4. Cobrir pagamento manual **e** Mercado Pago (webhook).

---

## 6. B4 — Job de expiração

`Orcamento#expirar(LocalDateTime)` já existe e valida o prazo. Falta o gatilho:

- `@Scheduled` (ex.: a cada 5 min) buscando orçamentos `PENDENTE` com `expira_em <= now()`;
- para cada um: `orcamento.expirar(now())` + gravar `OrcamentoExpirado` no outbox na mesma
  transação;
- idempotente: orçamento já expirado não gera novo evento.

Sem esse job, o OS nunca recebe `OrcamentoExpirado` e a OS fica presa em
`AGUARDANDO_APROVACAO`.

---

## 7. B5 — Listagem de orçamentos por OS (opcional)

`OrcamentoRepositoryPort#findByOrdemServicoUuid` e o adapter já existem. Expor:

```http
GET /api/v4/orcamentos?ordemServicoUuid=77777777-7777-7777-7777-777777777777
```

Com paginação e ordenação por `createdAt`. Não é bloqueante para o Execution, mas melhora a
operação e o suporte.

---

## 8. B6 — Porta do banco

`billing-rest/src/main/resources/application.properties` aponta para
`jdbc:postgresql://localhost:5435/mekano_billing`, a mesma porta do PostgreSQL do OS.

Ajuste:

- `docker-compose.yml`, `.env.example`, README e `application.properties` → `5437`;
- `BILLING_DB_PORT=5437`;
- validar que nenhum volume/container antigo continua na `5435`.

---

## 9. B7 — Idempotência

- Criar/usar `processed_events` no Billing (mesmo padrão do OS/Execution).
- Chave: `event_id` UNIQUE.
- Verificar antes do processamento e marcar após o sucesso, na mesma transação.
- Para o outbox, `event_id` UNIQUE e `MessageDeduplicationId = eventId`.

---

## 10. Configuração sugerida

```properties
# Consumo
mekano.events.inbound-queue-url=${BILLING_OS_EVENTS_QUEUE_URL:}
mekano.events.consumer-enabled=${BILLING_SQS_CONSUMER_ENABLED:false}
mekano.events.sqs-poll-interval=5s

# Publicação
mekano.events.outbound-queue-url=${OS_INBOUND_QUEUE_URL:}
mekano.events.relay-enabled=${BILLING_OUTBOX_RELAY_ENABLED:false}
mekano.events.outbox-interval=5s
mekano.events.outbox-batch-size=20
mekano.events.outbox-max-attempts=10

# Expiração
mekano.orcamento.expiracao-interval=5m
```

Dependências necessárias: `quarkus-amazon-sqs`, `quarkus-scheduler`,
`quarkus-jackson`, `url-connection-client` e o BOM
`io.quarkiverse.amazonservices:quarkus-amazon-services-bom:3.23.0`.

---

## 11. O que **não** muda no Billing

- O Billing continua dono de orçamento, pagamento e Mercado Pago.
- O Execution **não** consulta orçamento nem processa pagamento.
- O Billing **não** reserva/consome estoque — a reserva e o consumo permanecem no OS/Supplies.
- Nenhum endpoint existente precisa ser removido.
- Nenhuma migração destrutiva: `outbox_events` já existe; `processed_events` é adicionada.

---

## 12. Checklist de aceite

- [ ] `billing-os-events.fifo` + DLQ criadas e assinadas em `os-events.fifo` com filter policy.
- [ ] Consumer idempotente de `DiagnosticoFinalizado` funcional.
- [ ] `OrcamentoAprovado`/`Reprovado`/`Expirado` gravados no outbox e publicados em
      `os-inbound.fifo` com `MessageGroupId = osUuid`.
- [ ] `PagamentoConfirmado` publicado com `eventType` correto e `osUuid`.
- [ ] Relay do outbox com retry e `FAILED` após 10 tentativas.
- [ ] Job de expiração operante.
- [ ] `processed_events` no Billing.
- [ ] Banco em `5437`.
- [ ] Fluxo E2E Execution ↔ OS ↔ Billing validado em LocalStack.
- [ ] `./mvnw -B verify` verde.
