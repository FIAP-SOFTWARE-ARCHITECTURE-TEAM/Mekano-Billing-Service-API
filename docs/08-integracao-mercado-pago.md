# Integração Mercado Pago — Orders API com QR Code dinâmico

Este documento descreve o recurso **novo** `/api/v4/mercado-pago`, que integra o Billing à
[Orders API](https://www.mercadopago.com.br/developers/pt/reference/orders/online-payments/create/post)
do Mercado Pago usando **QR Code dinâmico**.

O recurso existente `/api/v4/pagamentos` **não foi alterado**. Ele continua sendo o fluxo manual de
registro/confirmação usado em demonstrações e testes.

## 1. Quando o pedido é criado

O pedido de pagamento do Mercado Pago deve ser criado **após a finalização da execução da OS**, e não
na aprovação do orçamento.

No `Mekano-API`, o fluxo atual é:

1. `OrdemDeServicoService.finalizarExecucao(...)` grava a OS como `FINALIZADA` e publica
   `OSFinalizadaEvent`.
2. `CobrancaEmitidaListener` chama `os.gerarCobranca(...)` (`AGUARDANDO_PAGAMENTO`) e publica
   `CobrancaGeradaEvent`.
3. **Nada consome `CobrancaGeradaEvent` hoje**: não há broker nem cliente HTTP para o Billing.

Enquanto o microsserviço de OS/broker não existe, o Billing expõe um **ingresso idempotente** que
pode ser chamado pelo `Mekano-API` atual (em teste) ou pelo futuro consumidor de fila:

```http
POST /api/v4/mercado-pago/pedidos
Content-Type: application/json

{ "orcamentoUuid": "00000000-0000-0000-0000-000000000000" }
```

Informe **`orcamentoUuid` OU `ordemServicoUuid`** (ao menos um). O `POST` aceita três formatos:

| Corpo enviado | Comportamento |
|---|---|
| `{ "orcamentoUuid": "..." }` | Usa o orçamento informado; precisa existir, estar `APROVADO` e ter uma OS vinculada. |
| `{ "ordemServicoUuid": "..." }` | O Billing busca os orçamentos da OS e exige **exatamente um** `APROVADO` (`0 → 404`, `>1 → 409`). |
| Ambos | Valida que o orçamento pertence à OS informada (`409` se divergir). |

Sem nenhum dos dois → `400`. Orçamento sem OS vinculada → `409`.

A chamada é idempotente por orçamento: se já existir pedido, retorna `200` com o pedido existente em
vez de criar outro.

### Identificadores

| Identificador | Onde aparece | O que é |
|---|---|---|
| `pedidoUuid` / `uuid` | rotas `/mercado-pago/pedidos/{pedidoUuid}` e campo `uuid` da resposta | UUID interno do pedido de pagamento no Billing. |
| `mercadoPagoOrderId` | resposta do pedido | ID da order no Mercado Pago. Não é usado nas rotas do Billing. |
| `externalReference` | resposta do pedido e Orders API | Referência `MEKANO_<uuid-do-pedido>` enviada ao Mercado Pago. |
| `orcamentoUuid` | body de criação e resposta | UUID interno do orçamento no Billing (`/orcamentos/{orcamentoUuid}`). |
| `ordemServicoUuid` | body de criação, query de listagem e resposta | UUID da OS no serviço de OS, externo ao Billing. |

O `uuid` do orçamento e o `uuid` do pagamento manual (`/pagamentos/{pagamentoUuid}`) também são UUIDs
internos do Billing, distintos entre si e do `mercadoPagoOrderId`.

## 2. Fluxo interno

1. O Billing resolve o orçamento e cria localmente um `PedidoPagamento` em `PENDENTE`.
2. `external_reference` e `idempotency_key` são gravados **antes** da chamada externa, com o formato
   `MEKANO_<uuid-do-pedido>`.
3. Após o commit local, um observer CDI `AFTER_SUCCESS` chama o gateway em uma transação separada
   (`REQUIRES_NEW`).
4. O gateway faz `POST /v1/orders` com:
   - `type: "qr"`
   - `config.qr.mode: "dynamic"`
   - `config.qr.external_pos_id`: POS já existente na conta do Mercado Pago
   - `total_amount` (string), `description` (até 150 caracteres), `external_reference` e
     `expiration_time` (duração ISO 8601, ex.: `PT24H`)
   - `transactions.payments[].amount` (string)
   - cabeçalho `X-Idempotency-Key`

A Orders API não aceita `notification_url` no corpo da order: a URL de webhook é configurada no
painel da aplicação no Mercado Pago. A variável `MERCADO_PAGO_NOTIFICATION_URL` serve para registrar
essa URL (inclusive a do ngrok) e é apenas informativa para o endpoint `/configuracao`.
5. Sucesso → `AGUARDANDO_PAGAMENTO` com `qr_data`.
   Falha → `FALHA` com `erro_mensagem`; o orçamento/OS **não** é revertido e o pedido pode ser
   reprocessado.
6. A confirmação chega por webhook (ou sincronização manual). Ao ficar `PAGO`, o Billing registra
   `PagamentoConfirmadoEvent` no outbox, agora incluindo `ordemServicoUuid`.

## 3. Endpoints

| Método | Rota | Função |
|---|---|---|
| `POST` | `/mercado-pago/pedidos` | Cria ou reaproveita o pedido de QR dinâmico (idempotente por orçamento) |
| `GET` | `/mercado-pago/pedidos/{pedidoUuid}` | Consulta o pedido pelo UUID interno do Billing |
| `GET` | `/mercado-pago/pedidos?ordemServicoUuid=...` | Lista os pedidos de uma OS pelo UUID da OS |
| `GET` | `/mercado-pago/pedidos/{pedidoUuid}/qrcode.png?size=320` | Gera o PNG do QR Code com ZXing |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/sincronizar` | Consulta o Mercado Pago pelo `mercadoPagoOrderId` e atualiza o status |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/tentar-novamente` | Reprocessa a criação no Mercado Pago (somente `PENDENTE`/`FALHA`) |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/cancelar` | Cancela no Mercado Pago e localmente |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/simular-pagamento` | Confirma manualmente em `fake`/dev/test |
| `POST` | `/mercado-pago/webhooks` | Recebe notificação do Mercado Pago e sincroniza |
| `GET` | `/mercado-pago/pos?external_id=...&external_store_id=...` | Lista caixas (POS) do vendedor; filtros opcionais |
| `GET` | `/mercado-pago/lojas?external_id=...` | Lista lojas do vendedor cadastrado; filtro opcional |
| `GET` | `/mercado-pago/configuracao` | Valida token, POS, URL de webhook e modo do gateway |

Não há endpoints para criar, alterar ou excluir lojas/POS. Esses recursos já existem na conta do
Mercado Pago e o Billing apenas os lista (com filtros opcionais). Sem filtros, a API do Mercado
Pago aplica os defaults de paginação (`offset=0` e `limit=30`).

### Documentação OpenAPI

Com a aplicação em execução, a documentação gerada fica em `/q/openapi` (JSON/YAML) e a interface
interativa em `/q/swagger-ui`. As descrições dos endpoints, parâmetros e DTOs deixam explícito qual
`uuid` cada rota espera: o `pedidoUuid` é o UUID interno do pedido no Billing, o `mercadoPagoOrderId`
é o ID da order no Mercado Pago, o `orcamentoUuid` é o UUID interno do orçamento e o
`ordemServicoUuid` é o UUID da OS no serviço de OS. O mesmo padrão é aplicado em `/orcamentos` e
`/pagamentos`.

### Exemplo de resposta de criação (`201`)

```json
{
  "uuid": "3f2d...",
  "ordemServicoUuid": "1a2b...",
  "orcamentoUuid": "9c8d...",
  "tipo": "qr",
  "modo": "dynamic",
  "status": "AGUARDANDO_PAGAMENTO",
  "valor": 150.00,
  "descricao": "Serviço Mercado Pago",
  "externalReference": "MEKANO_3f2d...",
  "mercadoPagoOrderId": "ORD...",
  "qrData": "000201...",
  "statusDetail": "created",
  "erroMensagem": null,
  "podeTentarNovamente": false,
  "criadoEm": "2026-12-07T10:00:00",
  "atualizadoEm": "2026-12-07T10:00:01",
  "pagoEm": null,
  "expiraEm": "2026-12-08T10:00:00",
  "ultimaSincronizacaoEm": null
}
```

Em falha do gateway, a resposta traz `status: "FALHA"`, `erroMensagem` e
`podeTentarNovamente: true`. Use `/tentar-novamente` ou repita o `POST`.

## 4. Máquina de estados

```
PENDENTE ──► AGUARDANDO_PAGAMENTO ──► PAGO ──► ESTORNADO
   │                  │
   └──► FALHA ────────┴──► CANCELADO
                      └──► EXPIRADO
```

- `PENDENTE` e `FALHA` permitem retentativa.
- `PAGO`, `CANCELADO`, `EXPIRADO` e `ESTORNADO` são finais para novos processamentos.
- `confirmarPagamento` é idempotente: um pedido já `PAGO` não gera novo evento de outbox.

## 5. Configuração

Variáveis em `.env` (fora do git; `.env.example` documenta os nomes):

```env
MERCADO_PAGO_GATEWAY=fake           # fake | mercado-pago
MERCADO_PAGO_ACCESS_TOKEN=
MERCADO_PAGO_USER_ID=
MERCADO_PAGO_EXTERNAL_POS_ID=
MERCADO_PAGO_NOTIFICATION_URL=
MERCADO_PAGO_WEBHOOK_SECRET=
MERCADO_PAGO_PERMITIR_SIMULACAO=true
```

Observações:

- `MERCADO_PAGO_EXTERNAL_POS_ID` é o `external_id` do POS, **não** o `id` numérico.
- `MERCADO_PAGO_USER_ID` é usado apenas na consulta de lojas.
- Em `%prod`, o gateway padrão é `mercado-pago` e a simulação é desabilitada por padrão.
- Em `%dev`/`%test`, o gateway padrão é `fake` e a simulação é permitida.

### Modo `fake`

O gateway `fake` não faz chamadas externas. Ele cria identificadores `FAKE-...`, gera um `qr_data`
sintético, permite `simular-pagamento` e responde às consultas de POS/loja. É o modo usado pelos
testes automatizados.

## 6. Webhook e ngrok

O Mercado Pago precisa alcançar o Billing publicamente. Em desenvolvimento local:

```bash
ngrok http 8083
```

Configure a URL `https://<subdominio>.ngrok-free.app/api/v4/mercado-pago/webhooks` no painel da
aplicação no Mercado Pago (Webhooks/Notificações) e registre o mesmo valor em
`MERCADO_PAGO_NOTIFICATION_URL` para conferência em `/configuracao`. A Orders API não recebe a URL
no corpo da order, então não é necessário reiniciar a API ao trocar o ngrok — apenas atualize o
painel.

O webhook aceita o formato da Orders API:

```json
{
  "type": "order",
  "action": "order.processed",
  "data": { "id": "ORD..." }
}
```

O Billing extrai `data.id`, localiza o pedido por `mercado_pago_order_id` (ou
`external_reference`), consulta `GET /v1/orders/{id}` e sincroniza. Pedidos desconhecidos são
reconhecidos com `200` para evitar reentregas infinitas.

### Assinatura

A assinatura é obrigatória (RN-027). O Billing confere o cabeçalho `x-signature` (`ts` + `v1`, HMAC-SHA256 do
manifesto `id:<data.id>;request-id:<x-request-id>;ts:<ts>;`) com `MERCADO_PAGO_WEBHOOK_SECRET`. Antes de
interpretar o corpo, o Billing já exige o segredo configurado, o cabeçalho presente e o `ts` dentro da janela;
sem isso, ou com assinatura inválida, a resposta é `401` (nunca `400` por corpo inválido sem assinatura).

### Estorno informado pelo gateway

Quando a consulta devolve `refunded` e o pedido está `PAGO`, o Billing marca `ESTORNADO` e emite
`PagamentoEstornado` uma única vez (RN-004). Reenvios do mesmo webhook são idempotentes. Se o pedido não estava
pago, o aviso é ignorado com log; webhook e sincronização nunca respondem `422` por isso.

O endpoint de webhook é o único público (`@Publico`); os demais exigem JWT.

## 7. QR Code PNG

`GET /mercado-pago/pedidos/{pedidoUuid}/qrcode.png?size=320` gera a imagem a partir de `qr_data`
com ZXing (`core` + `javase`). O `pedidoUuid` é o UUID interno do pedido no Billing. `size` deve
estar entre 100 e 1000.

- `404` se o pedido não existir.
- `409` se o QR ainda não estiver disponível (pedido `PENDENTE`/`FALHA`).
- `400` se `size` estiver fora do intervalo.

## 8. Outbox e integração futura

Ao confirmar o pagamento, o evento `PagamentoConfirmadoEvent` é gravado em `outbox_events` com:

```json
{
  "pagamentoUuid": "<uuid-do-pedido>",
  "orcamentoUuid": "...",
  "ordemServicoUuid": "...",
  "referenciaExterna": "MEKANO_...",
  "valor": 150.00,
  "confirmadoEm": "2026-12-07T10:05:00"
}
```

O payload usa `valor` como número simples (sem objeto aninhado). O evento permanece `PENDING` até a
etapa de mensageria existir; isso é esperado nesta fase.

**Fora deste repositório (futuro `Mekano-API`/microsserviço de OS):** publicar
`CobrancaGeradaEvent`/`CobrancaEmitidaEvent` após o commit, enriquecer o evento com `orcamentoUuid`
e chamar o ingresso do Billing (ou publicar no broker). Não chamar o Billing de dentro do
`CobrancaEmitidaListener`, que roda dentro da transação da OS.

## 9. Testes

- `PedidoPagamentoTest` — transições do agregado.
- `PedidoPagamentoServiceTest` — criação por OS ou por orçamento, idempotência, falha do gateway,
  sincronização e simulação.
- `BillingPersistenceIntegrationTest` — Flyway V5, persistência, consultas e outbox com OS.
- `MercadoPagoResourceTest` — REST, QR PNG, webhook idempotente, simulação, configuração,
  consultas de POS/loja com gateway de teste, criação por orçamento/OS e documentação OpenAPI.
- Regressão do fluxo manual em `BillingResourceTest`.

Os testes Quarkus usam PostgreSQL 16 via DevServices e exigem Docker em execução.
