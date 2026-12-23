# Mekano Billing Service API

[![Quality Gate](https://sonarcloud.io/api/project_badges/measure?project=FIAP-SOFTWARE-ARCHITECTURE-TEAM_Mekano-Billing-Service-API&metric=alert_status)](https://sonarcloud.io/summary/overall?id=FIAP-SOFTWARE-ARCHITECTURE-TEAM_Mekano-Billing-Service-API) [![Cobertura](https://sonarcloud.io/api/project_badges/measure?project=FIAP-SOFTWARE-ARCHITECTURE-TEAM_Mekano-Billing-Service-API&metric=coverage)](https://sonarcloud.io/summary/overall?id=FIAP-SOFTWARE-ARCHITECTURE-TEAM_Mekano-Billing-Service-API)

Serviço de **orçamentos, adendos e pagamentos**: gera o orçamento a partir do diagnóstico, controla o prazo de 72 h, cobra pelo Mercado Pago (ou registro manual), estorna e avisa o cliente por WhatsApp.

**Banco: PostgreSQL (relacional, próprio).** Valores financeiros e unicidade (um orçamento vigente por OS, um pagamento por cobrança) exigem transações e restrições do banco; o outbox participa da mesma transação.

Stack: Java 17, Quarkus 3.36, Maven multi-módulo, Flyway, Cucumber.

## Arquitetura do produto

```mermaid
flowchart LR
    U["Cliente e equipe"] -->|login| SLS["Serverless: login JWT"]
    SLS -->|REST interno| REG["Registry<br/>PostgreSQL"]
    U -->|REST com JWT| OS["OS<br/>PostgreSQL"]
    U -->|REST com JWT| BIL["Billing<br/>PostgreSQL"]
    U -->|REST com JWT| EXE["Execution<br/>DynamoDB"]
    U -->|REST com JWT| REG
    U -->|REST com JWT| SUP["Supplies<br/>PostgreSQL"]
    OS -->|"SNS os-events.fifo"| BIL
    OS -->|"SNS os-events.fifo"| EXE
    OS -->|"SNS os-events.fifo"| SUP
    BIL -->|"SQS os-inbound.fifo"| OS
    EXE -->|"SQS os-inbound.fifo"| OS
    SUP -->|"SQS os-inbound.fifo"| OS
    OS -->|REST| REG
    SUP -->|REST| REG
    BIL -->|REST| REG
    BIL -->|REST| OS
    EXE -->|REST| OS
    BIL <-->|"pagamento e webhook"| MP["Mercado Pago"]
    BIL -->|avisos| WA["Evolution API (WhatsApp)"]
    classDef atual fill:#ffd54f,stroke:#e65100,stroke-width:3px,color:#000
    class BIL atual
```

## Eventos deste serviço

```mermaid
flowchart LR
    T["SNS os-events.fifo"] -->|"DiagnosticoFinalizado, OSFinalizada, OSCancelada, RefazerOrcamentoSolicitado"| Q["SQS billing-os-events.fifo"]
    Q --> BIL["Billing"]
    BIL -->|"OrcamentoGerado, OrcamentoAprovado, OrcamentoReprovado, OrcamentoExpirado, PagamentoConfirmado, PagamentoEstornado, CobrancaFalhou"| IN["SQS os-inbound.fifo (OS)"]
```

## Saga coreografada

**Escolha:** Saga coreografada por eventos, sem orquestrador central (RN-049, ADR-010).

**Justificativa:** os serviços ficam menos acoplados, não há um orquestrador que seja ponto único de falha e a solução reaproveita o que a OS e a Execução já usavam (outbox transacional e consumidor idempotente por `eventId`). O custo é que o fluxo fica distribuído e precisa ser rastreado pelos eventos, o que é compensado com `X-Correlation-Id` e `traceparent` propagados nas mensagens.

| Passo | Eventos | Se falhar ou for desfeito | Quem compensa |
|---|---|---|---|
| 1. Abertura da OS | `OrdemDeServicoCriada` (OS) | `OSCancelada` | Execution tira a OS da fila |
| 2. Diagnóstico e orçamento | `DiagnosticoFinalizado` (OS), `OrcamentoGerado` (Billing) | `OrcamentoReprovado` ou `OrcamentoExpirado` (72 h) | OS cancela a OS (no adendo, só descarta os itens pendentes) |
| 3. Aprovação e reserva de peças | `OrcamentoAprovado` (Billing), `ReservaPecasSolicitada` (OS) | `ReservaPecasRecusada` (Supplies): peça inexistente ou inativa | OS volta a aguardar aprovação e publica `RefazerOrcamentoSolicitado`; Billing refaz o orçamento; Execution tira a OS da fila |
| 4. Finalização e cobrança | `ExecucaoFinalizada` (Execution), `OSFinalizada` (OS) | `CobrancaFalhou` (Billing) | OS volta ao status anterior; Supplies desfaz a baixa; Execution reabre o reparo |
| 5. Pagamento e entrega | `PagamentoConfirmado` (Billing) | `PagamentoEstornado` | OS bloqueia a entrega |
| Cancelamento da OS | `OSCancelada` (OS) | etapa terminal | Supplies libera e devolve peças; Billing cancela a cobrança ou estorna; Execution encerra |

**O que este serviço compensa:** refaz o orçamento quando a reserva de peças é recusada (`RefazerOrcamentoSolicitado`); cancela o pedido em aberto ou estorna o pago quando a OS é cancelada; e publica `CobrancaFalhou` quando a cobrança automática falha, o que dispara a compensação nos demais.

## Executar localmente

Pré-requisitos: Java 17, Docker e Node.js (para gerar o token de teste).

```bash
cp .env.example .env                          # gateway fake, integrações simuladas
export $(node scripts/gerar-jwt-teste.mjs)    # JWT_PUBLIC_KEY e JWT_TESTE (15 min)
docker compose up -d --build                  # API 8083, PostgreSQL 5435
```

Sem `.env`, o Compose usa o gateway real do Mercado Pago sem simulação. Detalhes em [docs/06-operacao-local.md](docs/06-operacao-local.md) e [docs/08-integracao-mercado-pago.md](docs/08-integracao-mercado-pago.md). `docker compose down -v` apaga o volume local do Billing.

## API

Prefixo `/api/v4`: `/orcamentos` (criar, consultar, aprovar, reprovar, adendos), `/pagamentos` (manual) e `/mercado-pago` (pedidos, QR, sincronização, simulação em dev/test, webhook). Todas as rotas exigem JWT, exceto o webhook, validado por `x-signature`. Erros em `application/problem+json` (`400` entrada inválida, `409` conflito de estado).

Swagger UI em `http://localhost:8083/q/swagger-ui` e OpenAPI em `/q/openapi`, **habilitados em todos os perfis**.

No cluster, o Ingress só publica a API (não publica `/q`), então use port-forward:

```bash
kubectl -n mekano port-forward svc/mekano-billing-service 9080:80
# http://localhost:9080/q/swagger-ui
```

Coleções Postman: [serviço](docs/postman/mekano-billing-service.postman_collection.json) (variável `token`) e [Mercado Pago](docs/postman/mekano-billing-mercado-pago.postman_collection.json).

## Testes e cobertura

```bash
./mvnw -B -ntp verify   # requer Docker (PostgreSQL via DevServices)
```

Relatório agregado: `billing-coverage/target/site/jacoco/index.html`. O build falha abaixo de **80%** de instruções e linhas (RN-052).

**Evidência medida com JaCoCo em 22/12/2026** (`verify` local com sucesso: 315 testes, 0 falhas, 0 erros, 0 ignorados):

| Escopo | Linhas | Instruções | Ramos |
|---|---|---|---|
| Agregado (4 módulos) | **91,4%** (2370/2592) | 90,3% | 73,5% |

SonarCloud: [FIAP-SOFTWARE-ARCHITECTURE-TEAM_Mekano-Billing-Service-API](https://sonarcloud.io/summary/overall?id=FIAP-SOFTWARE-ARCHITECTURE-TEAM_Mekano-Billing-Service-API). O plano Free só analisa a branch principal e os PRs voltados para ela, então os badges refletem essa branch e podem não incluir o que ainda está em PR.

## Testes BDD (RN-054)

Cenários Gherkin em português, em [billing-rest/src/test/resources/features](billing-rest/src/test/resources/features), rodam com Cucumber dentro da aplicação no `verify` e cobrem fluxo completo, orçamento, adendo, pagamento, falha de cobrança e cancelamento. API, autenticação, consumidor, outbox, jobs e PostgreSQL são reais; Mercado Pago, SQS, OS, Registry e WhatsApp são simulados. Relatório: `billing-rest/target/cucumber-reports/cucumber.html` (o CI do PR publica como artefato).

## CI/CD e deploy

- **CI** ([ci.yml](.github/workflows/ci.yml)), em push e PR para `main`: `verify` (com o gate), Newman e SonarCloud.
- **CD** ([cd.yml](.github/workflows/cd.yml)), em push na `main` ou manual: imagem no GHCR, `terraform/app` (fila `billing-os-events.fifo`, assinatura no SNS, IRSA) e deploy no EKS `mekano-eks`, namespace `mekano`. O banco é criado por [infra-database.yml](.github/workflows/infra-database.yml). Rede e cluster vêm do repositório da OS, que deve ser aplicado antes.
- Secrets do GitHub: `GHCR_PULL_TOKEN`, `EVOLUTION_API_KEY`, `MERCADO_PAGO_ACCESS_TOKEN`, `MERCADO_PAGO_WEBHOOK_SECRET`. Variáveis: `AWS_ROLE_ARN`, `REGISTRY_API_URL`, `OS_API_URL`, `AUTH_API_URL`, `EVOLUTION_API_URL`, `BILLING_NUMERO_RECEPCAO`, `MERCADO_PAGO_EXTERNAL_POS_ID`. O passo "Validar pré-requisitos do deploy" aponta o que faltar.
- A chave pública do JWT e o segredo do serviço `billing` vêm do Secrets Manager criado pelo Serverless, não do GitHub.

> **Estado do deploy:** os workflows, o Terraform e os manifestos existem no repositório, mas o deploy da fase 4 **ainda não foi executado nem validado na AWS** (22/12/2026). A integração real com Mercado Pago e o envio real por WhatsApp também não foram validados nos testes automatizados.

## Observabilidade

- Métricas Prometheus em `/q/metrics`; os pods têm as anotações `prometheus.io/*`.
- Logs em JSON no perfil `prod`, com `X-Correlation-Id` (recebido ou gerado) e `traceId`.
- Traces OpenTelemetry por OTLP (`OTEL_EXPORTER_OTLP_ENDPOINT`, desligue com `OTEL_SDK_DISABLED=true`); o contexto segue nas mensagens pelo atributo `traceparent`.
- Métricas próprias, entre elas `billing_outbox_falha_definitiva_total`.
- Painéis, alertas e a pilha (Prometheus, Grafana, Loki, Tempo, Alloy) ficam em [Mekano-infrastructure-Observability](https://github.com/FIAP-SOFTWARE-ARCHITECTURE-TEAM/Mekano-infrastructure-Observability).

## Documentação

Índice em [docs/README.md](docs/README.md): [arquitetura](docs/01-arquitetura.md), [modelo de dados](docs/03-modelo-de-dados.md), [cenários BDD](docs/07-aceitacao-bdd.md), [Evolution API](docs/05-evolution-whatsapp.md).

## Repositórios do produto

- [OS (ordem de serviço, rede e cluster)](https://github.com/FIAP-SOFTWARE-ARCHITECTURE-TEAM/Mekano-OS-Service-API)
- [Registry (cadastros)](https://github.com/FIAP-SOFTWARE-ARCHITECTURE-TEAM/Mekano-Registry-Service-API)
- [Supplies (estoque e compras)](https://github.com/FIAP-SOFTWARE-ARCHITECTURE-TEAM/Mekano-Supplies-Purchase-Request-Service-API)
- [Execution (fila e produção)](https://github.com/FIAP-SOFTWARE-ARCHITECTURE-TEAM/Mekano-Execution-Service-API)
- [Serverless (login)](https://github.com/FIAP-SOFTWARE-ARCHITECTURE-TEAM/Mekano-Serverless)
- [Observabilidade](https://github.com/FIAP-SOFTWARE-ARCHITECTURE-TEAM/Mekano-infrastructure-Observability)
- [Documentação do produto](https://github.com/FIAP-SOFTWARE-ARCHITECTURE-TEAM/Mekano-DOCS)
