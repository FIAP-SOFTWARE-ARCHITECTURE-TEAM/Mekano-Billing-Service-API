# Plano de execução — Mekano Billing Service API

O plano de etapas continua identificando T4, T5 e T6 pelos nomes originais, mas, por solicitação, as três foram implementadas na única branch local `feature/entities-resources-databases`. Não foram criadas branches separadas nem commits. A etapa T10 (Mercado Pago) está implementada na branch `feature/mercado-pago`, ainda sem commit, para validação manual do fluxo antes do fechamento.

## Etapas, objetivo e aceite

| Etapa | Branch de referência | Objetivo | Situação |
|---:|---|---|---|
| 0 | `start` | Bootstrap/documentação | Implementada anteriormente |
| T1 | `feature/billing-foundation` | POMs, wrapper, skeleton e CI | Implementada |
| T2 | `feature/billing-domain` | Modelo financeiro e regras puras | Implementada |
| T3 | `feature/billing-use-cases` | Casos de uso e ports | Implementada |
| T4 | `feature/billing-persistence-outbox` | Entidades, adapters, migrations e outbox | Implementada nesta branch conjunta |
| T5 | `feature/billing-rest-api` | REST, DTOs, validação, erros e testes | Implementada nesta branch conjunta |
| T6 | `feature/billing-local-runtime` | Dockerfile e Compose local | Implementada nesta branch conjunta |
| T7 | `feature/billing-acceptance-docs` | Cenários BDD/Postman | Implementada |
| T8 | `feature/billing-quality-gates` | Gates CI e cobertura mínima de 80% | Pendente |
| T9 | `feature/billing-evolution-whatsapp` | Saída WhatsApp pela Evolution | Pendente; iniciar só após T7/T8 |
| T10 | `feature/mercado-pago` | Orders API com QR dinâmico, webhook e simulação | Implementada na branch `feature/mercado-pago`; integração automática com a OS pendente |

T4–T6 foram implementadas sem alterar `main`, sem commit/push e sem introduzir Evolution, broker ou webhook. A integração de respostas via webhook segue fora do escopo atual.

T7 foi entregue na branch `feature/billing-acceptance-docs` apenas com artefatos de aceitação — cenários BDD e coleção Postman —, sem alteração de código de negócio.

## Estado entregue em T4–T6

O schema Flyway do Billing inicia em V1 e contém `orcamentos`, `itens_orcamento`, `pagamentos` e `outbox_events` até V4. Os adapters implementam os ports de orçamento, pagamento e outbox; os services agora são beans CDI e transacionam escritas. REST usa `/api/v4`, DTOs e `application/problem+json`; todos os endpoints estão públicos neste estágio, sem serviço de identidade ou enforcement de autenticação/autorização. Compose tem somente API Billing e PostgreSQL 16 próprio.

## Estado entregue em T7

Os cenários de aceitação Gherkin estão em [`07-aceitacao-bdd.md`](07-aceitacao-bdd.md), com rastreabilidade para os endpoints e para a coleção Postman. A coleção executável em [`postman/mekano-billing-service.postman_collection.json`](postman/mekano-billing-service.postman_collection.json) cobre o fluxo feliz de orçamento, reprovação, pagamento com confirmação idempotente e respostas de erro RFC 7807 (`400`/`404`/`409`/`422`). A execução automatizada no CI fica para T8.

## Estado entregue em T10 — Mercado Pago

A etapa está implementada na branch `feature/mercado-pago`, sem commit, para validação manual do
fluxo antes do fechamento. O recurso `/api/v4/mercado-pago` integra a Orders API com QR Code
dinâmico em um agregado próprio (`PedidoPagamento`, migration `V5`). O `/pagamentos` manual
permanece inalterado.

- Ingresso idempotente `POST /mercado-pago/pedidos` com `{ ordemServicoUuid?, orcamentoUuid? }`
  (ao menos um dos dois).
- Criação local em `PENDENTE` e chamada ao gateway após o commit, em transação separada.
- `AGUARDANDO_PAGAMENTO` com `qr_data`; falha vira `FALHA` retentável.
- Webhook e sincronização manual; ao pagar, `PagamentoConfirmadoEvent` vai ao outbox com
  `ordemServicoUuid`.
- QR PNG com ZXing, simulação em `fake`/dev/test, consultas somente leitura de POS/loja e endpoint
  de configuração.
- Detalhes em [`08-integracao-mercado-pago.md`](08-integracao-mercado-pago.md).

A chamada automática a partir da finalização da OS continua fora deste repositório: o
`Mekano-API` ainda não publica evento após o commit nem possui broker. O endpoint do Billing é o
ingresso de teste; o futuro consumidor de fila reutiliza o mesmo caso de uso.

### Verificação da T10

A suíte completa roda com Docker ativo (`Rancher Desktop` ou equivalente) por causa do PostgreSQL
16 DevServices:

```bash
./mvnw -B -ntp verify
```

Resultado atual: **65 testes, 0 falhas**, com `billing-domain` (22), `billing-application` (22),
`billing-infrastructure` (7, incluindo Flyway V1–V5, persistência e outbox) e `billing-rest`
(14, incluindo webhook, QR PNG e simulação). O ambiente `fake` não faz chamadas externas; a
validação com a Orders API real exige `.env` preenchido e webhook público (ngrok).

## Autenticação ainda não implementada

Os microsserviços irmãos não fornecem serviço de identidade/JWT para o Billing. Como referência legada, o GET de orçamento usava `admin`, `atendente`, `mecanico` e `cliente`; aprovar/reprovar eram públicos por UUID; a criação atual do Billing não tinha equivalente legado. A confirmação de pagamento usava `admin`/`financeiro` em `OrdemDeServicoResource.confirmarPagamento` (AGENTS.md registra a mesma política para `PagamentoResource`). Esses papéis são apenas documentais e não são aplicados. A confirmação atual é lançamento manual de referência/estado; não confirma nem valida transação por integração com gateway.

## Etapas anteriores

T1 criou o parent Maven, quatro módulos, wrapper e CI de build; T2 criou aggregates, VOs, estados e eventos puros; T3 implementou orçamento/pagamento e idempotência com testes Mockito. Ver histórico no repositório, sem assumir ancestralidade das branches antigas, pois merges squash podem ter integrado seu conteúdo.
