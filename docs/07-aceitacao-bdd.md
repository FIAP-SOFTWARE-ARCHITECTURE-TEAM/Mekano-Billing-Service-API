# Cenários de aceitação (BDD/Gherkin) — Mekano Billing Service

Cenários de aceitação do serviço de orçamentos e pagamentos (`/api/v4`), derivados do comportamento real entregue em T4–T6. Eles servem como base para UAT manual, para a coleção Postman e para uma futura automação (T8).

> **Automação:** os cenários executáveis do build (RN-054) estão em `billing-rest/src/test/resources/features`; este documento segue como roteiro de UAT manual.
>
> **Base local:** `http://localhost:8083/api/v4` (Docker Compose ou `quarkus:dev`). Os endpoints exigem `Authorization: Bearer <JWT>` com o perfil da rota; só o webhook do Mercado Pago é público (assinatura `x-signature`).
>
> **Erros de domínio/validação:** retornam `application/problem+json` com `type`, `title`, `status`, `detail` e `instance`. Validação de payload (`400`), recurso inexistente (`404`) e conflito de estado/regra (`409`) seguem esse formato.

## Rastreabilidade

| Cenário | Endpoint | Coleção Postman |
|---|---|---|
| Orçamento criado com status `PENDENTE` | `POST /orcamentos` | 1. Orçamentos → Criar orçamento |
| Consulta de orçamento existente | `GET /orcamentos/{uuid}` | 1. Orçamentos → Consultar orçamento |
| Aprovação de orçamento pendente | `POST /orcamentos/{uuid}/aprovar` | 1. Orçamentos → Aprovar orçamento |
| Reprovação de orçamento pendente | `POST /orcamentos/{uuid}/reprovar` | 2. Reprovação → Reprovar orçamento |
| Início de pagamento de orçamento aprovado | `POST /pagamentos` | 3. Pagamentos → Iniciar pagamento |
| Consulta de pagamento | `GET /pagamentos/{uuid}` | 3. Pagamentos → Consultar pagamento |
| Confirmação manual e idempotência | `POST /pagamentos/{uuid}/confirmar` | 3. Pagamentos → Confirmar / Replay |
| Recurso inexistente | `GET /orcamentos/{uuid}` | 4. Erros → 404 |
| Pagamento de orçamento não aprovado | `POST /pagamentos` | 4. Erros → 409 |
| Payload inválido | `POST /orcamentos` | 4. Erros → 400 |

---

## Feature: Ciclo de vida do orçamento

Como operador do Billing
Quero criar, consultar, aprovar e reprovar orçamentos
Para controlar o ciclo financeiro sem depender de outros serviços.

### Cenário: Criar orçamento válido
- **Dado** uma descrição não vazia e ao menos um item com quantidade e valor unitário positivos
- **Quando** envio `POST /orcamentos`
- **Então** recebo `201 Created`, `Location` para o recurso e o corpo com `uuid`
- **E** o `status` é `PENDENTE`
- **E** o `valorTotal` é a soma dos subtotais dos itens
- **E** quando `ordemServicoUuid` é informado, `expiraEm` é preenchido (72h); sem OS, `expiraEm` é nulo

### Cenário: Rejeitar orçamento sem itens
- **Dado** um payload com `itens` vazio
- **Quando** envio `POST /orcamentos`
- **Então** recebo `400 Bad Request` em `application/problem+json`

### Cenário: Consultar orçamento existente
- **Dado** um orçamento previamente criado
- **Quando** envio `GET /orcamentos/{uuid}`
- **Então** recebo `200 OK` com descrição, itens, total, status e datas

### Cenário: Consultar orçamento inexistente
- **Dado** um UUID não cadastrado
- **Quando** envio `GET /orcamentos/{uuid}`
- **Então** recebo `404 Not Found` em `application/problem+json`

### Cenário: Aprovar orçamento pendente
- **Dado** um orçamento `PENDENTE` e não vencido
- **Quando** envio `POST /orcamentos/{uuid}/aprovar`
- **Então** recebo `200 OK` com `status = APROVADO`

### Cenário: Aprovação idempotente
- **Dado** um orçamento já `APROVADO`
- **Quando** repito `POST /orcamentos/{uuid}/aprovar`
- **Então** recebo `200 OK`, sem erro e sem alterar o recurso

### Cenário: Reprovar orçamento pendente
- **Dado** um orçamento `PENDENTE` e não vencido
- **Quando** envio `POST /orcamentos/{uuid}/reprovar`
- **Então** recebo `200 OK` com `status = REPROVADO`

### Cenário: Rejeitar transição inválida
- **Dado** um orçamento `APROVADO`
- **Quando** envio `POST /orcamentos/{uuid}/reprovar`
- **Então** recebo `409` em `application/problem+json`
- **E** o status permanece `APROVADO`

---

## Feature: Pagamentos e outbox transacional

Como operador financeiro
Quero iniciar e confirmar o pagamento de um orçamento aprovado
Para que o lançamento e o evento de outbox sejam gravados de forma atômica.

### Cenário: Iniciar pagamento de orçamento aprovado
- **Dado** um orçamento `APROVADO`
- **Quando** envio `POST /pagamentos` com `orcamentoUuid`
- **Então** recebo `201 Created` com `uuid`, `valor` igual ao total do orçamento e `status = AGUARDANDO_PAGAMENTO`

### Cenário: Início idempotente por orçamento
- **Dado** um orçamento aprovado que já possui pagamento
- **Quando** repito `POST /pagamentos` para o mesmo `orcamentoUuid`
- **Então** recebo `201` com o mesmo pagamento existente (um pagamento por orçamento)

### Cenário: Rejeitar pagamento de orçamento não aprovado
- **Dado** um orçamento `PENDENTE` ou `REPROVADO`
- **Quando** envio `POST /pagamentos`
- **Então** recebo `409 Conflict` em `application/problem+json`

### Cenário: Rejeitar pagamento de orçamento inexistente
- **Dado** um `orcamentoUuid` não cadastrado
- **Quando** envio `POST /pagamentos`
- **Então** recebo `404 Not Found` em `application/problem+json`

### Cenário: Consultar pagamento
- **Dado** um pagamento previamente iniciado
- **Quando** envio `GET /pagamentos/{uuid}`
- **Então** recebo `200 OK` com valor, status, referência externa e datas

### Cenário: Confirmar pagamento aguardando confirmação
- **Dado** um pagamento `AGUARDANDO_PAGAMENTO`
- **Quando** envio `POST /pagamentos/{uuid}/confirmar` com `referenciaExterna`
- **Então** recebo `200 OK` com `status = CONFIRMADO`, `referenciaExterna` persistida e `confirmadoEm` preenchido
- **E** um evento `PagamentoConfirmadoEvent` é gravado em `outbox_events` na mesma transação

### Cenário: Confirmação idempotente
- **Dado** um pagamento `CONFIRMADO` com `referenciaExterna = manual-ref-1`
- **Quando** repito a confirmação com a mesma referência
- **Então** recebo `200 OK` com o mesmo pagamento, sem novo evento

### Cenário: Conflito de referência na confirmação
- **Dado** um pagamento `CONFIRMADO` com `manual-ref-1`
- **Quando** envio a confirmação com `manual-ref-2`
- **Então** recebo `409 Conflict` em `application/problem+json`

### Cenário: Referência externa ausente
- **Dado** um pagamento `AGUARDANDO_PAGAMENTO`
- **Quando** envio `POST /pagamentos/{uuid}/confirmar` sem body ou com `referenciaExterna` em branco
- **Então** recebo `400 Bad Request` em `application/problem+json` (Bean Validation)

---

## Como executar

### Opção 1 — Postman
1. Suba o ambiente: `docker compose up -d --build` (API em `http://localhost:8083`).
2. Importe `docs/postman/mekano-billing-service.postman_collection.json`.
3. Confirme a variável `baseUrl` (`http://localhost:8083/api/v4`).
4. Execute a coleção na ordem das pastas (Collection Runner). As pastas 1 e 2 criam os UUIDs usados nas demais.

### Opção 2 — Newman (CLI)
```bash
npx newman run docs/postman/mekano-billing-service.postman_collection.json \
  --env-var baseUrl=http://localhost:8083/api/v4
```

### Opção 3 — Swagger UI
Com a API no ar, abra `http://localhost:8083/q/swagger-ui` ou o OpenAPI em `http://localhost:8083/q/openapi`.

> A automação dos cenários no build pertence a T8. Esta etapa entrega a especificação de aceitação e a coleção executável, sem alterar o código de negócio.
