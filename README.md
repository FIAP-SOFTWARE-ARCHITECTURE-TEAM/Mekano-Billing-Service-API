# Mekano Billing Service API

Serviço de **orçamentos e faturamento/pagamentos** do Mekano. A fundação Java/Maven/Quarkus está configurada em quatro módulos seguindo Clean Architecture. O domínio e os casos de uso centrais estão implementados.

> **Estado atual:** T4–T6 entregaram persistência PostgreSQL/Flyway e outbox transacional, API REST `/api/v4` e runtime local Docker Compose; T7 adicionou cenários de aceitação BDD e coleção Postman em `feature/billing-acceptance-docs`. O recurso `/api/v4/mercado-pago` integra a Orders API com QR Code dinâmico, webhook, sincronização e simulação, mantendo o `/pagamentos` manual inalterado — implementado na branch `feature/mercado-pago`, ainda sem commit, para validação manual. A suíte `verify` está verde com 73 testes. O evento de confirmação fica no outbox como JSON persistente; não há broker nem dispatcher. A chamada automática na finalização da OS depende do futuro microsserviço de OS/broker. Todos os endpoints estão públicos neste estágio: não há serviço de identidade nem enforcement de autenticação/autorização. Os papéis legados descritos abaixo são apenas referência. Sonar/gate de cobertura e Evolution permanecem pendentes (T8–T9).

## Missão e limites

O Billing será responsável pelo ciclo de vida do orçamento e pelo registro/estado dos pagamentos. Deve manter esses dados no próprio serviço e referenciar recursos de outros serviços por identificadores, sem dependências de banco compartilhado.

Não é responsabilidade deste serviço manter ordens de serviço, catálogo de clientes/veículos/peças, estoque, movimentos de estoque ou entrega de veículos. O UUID da OS é uma referência externa sem FK; o Billing não atualiza seu estado.

## Fundação implementada

O domínio permanece puro. Os serviços de aplicação são beans CDI com constructor injection; operações de escrita usam `@Transactional`. Adapters JPA implementam os ports de orçamento, pagamento e outbox. O outbox e a confirmação do pagamento participam da mesma transação PostgreSQL.

| Etapa | Situação |
|---|---|
| T4 — persistência/outbox | Implementada: migrations Flyway próprias V1–V5, entidades e adapters JPA; testes Quarkus com PostgreSQL 16 DevServices. |
| T5 — REST | Implementada: orçamento, pagamento manual e Mercado Pago em `/api/v4`, DTOs validados, RFC 7807 para erros de domínio/validação e testes REST Assured. |
| T6 — runtime local | Implementada: Dockerfile fast-jar Java 17 e Compose isolado com Billing + PostgreSQL 16. |
| T10 — Mercado Pago | Implementada em `feature/mercado-pago`: Orders API com QR dinâmico, webhook, sincronização, simulação, QR PNG e consultas somente leitura de POS/loja; suíte `verify` com 73 testes verdes. |

| Tecnologia | Configuração atual |
|---|---|
| Java | 17 |
| Quarkus | 3.36.0 |
| Build | Maven multi-módulo; Maven Wrapper 3.3.4 com Maven 3.9.15 |
| Persistência | PostgreSQL 16, Hibernate ORM/Panache e Flyway V1–V5 |
| Integração de pagamento | Mercado Pago Orders API (`/v1/orders`), QR dinâmico, webhook e gateway `fake` para testes |
| Runtime local | Docker Compose: Billing API na porta 8083 e banco na 5435 |
| CI | `./mvnw -B -ntp verify` em push de `main`/`feature/**` e pull requests para `main` |

As versões seguem os padrões verificados nos repositórios Mekano Supplies e Registry.

## Endpoints de negócio

Base local: `http://localhost:8083/api/v4`.

| Método | Rota | Acesso |
|---|---|---|
| `POST` | `/orcamentos` | Público neste estágio |
| `GET` | `/orcamentos/{orcamentoUuid}` | Público neste estágio; UUID interno do orçamento |
| `POST` | `/orcamentos/{orcamentoUuid}/aprovar` | Público neste estágio, por UUID interno do orçamento |
| `POST` | `/orcamentos/{orcamentoUuid}/reprovar` | Público neste estágio, por UUID interno do orçamento |
| `POST` | `/pagamentos` | Público neste estágio |
| `GET` | `/pagamentos/{pagamentoUuid}` | Público neste estágio; UUID interno do pagamento |
| `POST` | `/pagamentos/{pagamentoUuid}/confirmar` | Público neste estágio; registro manual |
| `POST` | `/mercado-pago/pedidos` | Público neste estágio; idempotente por orçamento (informe `orcamentoUuid` ou `ordemServicoUuid`) |
| `GET` | `/mercado-pago/pedidos/{pedidoUuid}` | Público neste estágio; UUID interno do pedido |
| `GET` | `/mercado-pago/pedidos?ordemServicoUuid=...` | Público neste estágio; UUID da OS no serviço de OS |
| `GET` | `/mercado-pago/pedidos/{pedidoUuid}/qrcode.png` | Público neste estágio; PNG do QR |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/sincronizar` | Público neste estágio |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/tentar-novamente` | Público neste estágio |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/cancelar` | Público neste estágio |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/simular-pagamento` | Público em `fake`/dev/test |
| `POST` | `/mercado-pago/webhooks` | Público; notificação do Mercado Pago |
| `GET` | `/mercado-pago/pos`, `/mercado-pago/lojas`, `/mercado-pago/configuracao` | Público neste estágio; listagem somente leitura |

Erros de domínio e validação retornam `application/problem+json`. Como referência do monólito, o GET de orçamento usava `admin`, `atendente`, `mecanico` e `cliente`; aprovar/reprovar eram públicos por UUID, e a criação atual do Billing não tinha equivalente legado. A confirmação de pagamento seguia `admin`/`financeiro` no `OrdemDeServicoResource.confirmarPagamento` (AGENTS.md registra a mesma política para `PagamentoResource`). Esses papéis são apenas contexto histórico: não são aplicados pelo Billing. Ver [arquitetura](docs/01-arquitetura.md) e [operação](docs/06-operacao-local.md).

## Roadmap

O sequenciamento detalhado, dependências e critérios de aceite estão em [`docs/02-plano-de-tarefas.md`](docs/02-plano-de-tarefas.md).

1. `start`: bootstrap e documentação desta branch.
2. `feature/billing-foundation`: POMs, wrapper, skeleton Quarkus e CI de build (fundação implementada).
3. Domínio implementado em `feature/billing-domain`.
4. `feature/billing-use-cases`: casos de uso implementados.
5. T4–T6 (`feature/entities-resources-databases`): persistência/outbox, REST e runtime local implementados juntos nesta branch; os nomes planejados das etapas estão descritos no plano.
6. `feature/billing-acceptance-docs` (T7): cenários BDD em [`docs/07-aceitacao-bdd.md`](docs/07-aceitacao-bdd.md) e coleção Postman em [`docs/postman/`](docs/postman/) implementados.
7. `feature/billing-quality-gates` (T8): suíte de aceitação, relatório e gate de cobertura de 80% pendentes.
8. `feature/billing-evolution-whatsapp` (T9): Evolution continua pendente e só começa após os gates.
9. T10 — Mercado Pago (`feature/mercado-pago`): Orders API com QR dinâmico, webhook, sincronização, simulação e QR PNG implementados; integração automática via OS/broker pendente. Ver [`docs/08-integracao-mercado-pago.md`](docs/08-integracao-mercado-pago.md).

## Verificar o build

Com Java 17 e Docker disponíveis, valide todos os módulos com `.\mvnw.cmd -B -ntp verify` no Windows ou `./mvnw -B -ntp verify` em Linux/macOS. Os testes de integração usam PostgreSQL 16 via DevServices. Para subir o runtime local, execute `docker compose up -d --build`; sem `.env`, o Compose usa `billing-db`/`billing-api` com `QUARKUS_PROFILE=prod` e gateway `mercado-pago` sem simulação. Para testar o fluxo de pagamento localmente sem credenciais, crie `.env` a partir de `.env.example` (que define `MERCADO_PAGO_GATEWAY=fake` e habilita a simulação). O usuário e a senha do banco têm default `mekano`/`mekano` para desenvolvimento local. A API não exige autenticação neste estágio. Instruções completas estão em [`docs/06-operacao-local.md`](docs/06-operacao-local.md) e em [`docs/08-integracao-mercado-pago.md`](docs/08-integracao-mercado-pago.md).

O projeto segue um fluxo acadêmico resetável, sem produção. `docker compose down -v` apaga permanentemente o volume local próprio do Billing; não deve ser executado contra recursos compartilhados ou ambientes externos.

## Infraestrutura e Deploy (AWS / EKS)

A infraestrutura e o deploy são separados em stacks independentes integrados à infra compartilhada (VPC e EKS descobertos via `data` sources) e aos recursos de mensageria do `Mekano-OS-Service-API` (`os-events.fifo` e `os-inbound.fifo`), seguindo o padrão do ecossistema Mekano:

| Diretório | Escopo | Execução |
|---|---|---|
| `terraform/database/` | RDS PostgreSQL 16 exclusivo (`mekano_billing`), SG, Subnet Group e Secrets Manager (`mekano/<env>/mekano-billing-service/db`) | Manual ou via [infra-database.yml](.github/workflows/infra-database.yml) |
| `terraform/app/` | Fila SQS FIFO (`billing-os-events.fifo` + DLQ), assinatura em `os-events.fifo` (filtro `DiagnosticoFinalizado`) e IAM Role (IRSA com envio para `os-inbound.fifo`) | Automático no [cd.yml](.github/workflows/cd.yml) |
| `k8s/` | Manifests Kubernetes com Kustomize (`ServiceAccount`, `ConfigMap`, `Deployment`, `Service`, `Ingress` `/api/billing -> /api/v4`, `HPA`) | Automático no [cd.yml](.github/workflows/cd.yml) |

### Execução manual (opcional)

> Pré-requisitos: VPC e cluster EKS compartilhados provisionados e stack `terraform/app` do `Mekano-OS-Service-API` já aplicada (`os-events.fifo` e `os-inbound.fifo`).

```bash
# 1. Banco de dados (rodar primeiro)
cd terraform/database
cp backend.hcl.example backend.hcl && cp terraform.tfvars.example terraform.tfvars
terraform init -backend-config=backend.hcl
terraform apply

# 2. Recursos AWS da aplicação (SQS, assinatura SNS e IRSA)
cd ../app
cp backend.hcl.example backend.hcl && cp terraform.tfvars.example terraform.tfvars
terraform init -backend-config=backend.hcl
terraform apply

# 3. Deploy no EKS
aws eks update-kubeconfig --name mekano-shared-eks --region us-east-1
kubectl apply -k ../../k8s/overlays/prod
```

### Secrets e Variables no GitHub Actions

- **Secrets:** `GHCR_PULL_TOKEN` (PAT com `read:packages`), `MERCADO_PAGO_ACCESS_TOKEN` (opcional em modo `fake`), `MERCADO_PAGO_WEBHOOK_SECRET` (opcional)
- **Variables:** `AWS_ROLE_ARN` (OIDC), `AWS_REGION`, `VPC_NAME`, `EKS_CLUSTER_NAME`, `K8S_NAMESPACE`, `TF_STATE_BUCKET`, `GHCR_PULL_USER`, `MERCADO_PAGO_GATEWAY`, `MERCADO_PAGO_PERMITIR_SIMULACAO`, `MERCADO_PAGO_USER_ID`, `MERCADO_PAGO_EXTERNAL_POS_ID`, `MERCADO_PAGO_NOTIFICATION_URL`

## Documentação

- [Índice de documentos](docs/README.md)
- [Escopo e limites](docs/00-escopo.md)
- [Arquitetura](docs/01-arquitetura.md)
- [Plano de execução e branches](docs/02-plano-de-tarefas.md)
- [Modelo de dados e migrations](docs/03-modelo-de-dados.md)
- [Testes e qualidade](docs/04-testes-e-qualidade.md)
- [Guia independente da Evolution API](docs/05-evolution-whatsapp.md)
- [Operação local](docs/06-operacao-local.md)
- [Cenários de aceitação BDD](docs/07-aceitacao-bdd.md)
- [Integração Mercado Pago](docs/08-integracao-mercado-pago.md)
- [Estado do workflow](.github/workflows/README.md)
