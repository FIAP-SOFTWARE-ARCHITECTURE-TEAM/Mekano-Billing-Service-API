# Mekano Billing Service API

Serviço de **orçamentos e faturamento/pagamentos** do Mekano. A fundação Java/Maven/Quarkus está configurada em quatro módulos seguindo Clean Architecture. O domínio e os casos de uso centrais estão implementados.

> **Estado atual:** T4–T6 entregaram persistência PostgreSQL/Flyway e outbox transacional, API REST `/api/v4` e runtime local Docker Compose; T7 adicionou cenários de aceitação BDD e coleção Postman em `feature/billing-acceptance-docs`. O recurso `/api/v4/mercado-pago` integra a Orders API com QR Code dinâmico, webhook, sincronização e simulação, mantendo o `/pagamentos` manual inalterado — entregue em `feature/mercado-pago`. A onda 5 (`feature/billing-onda-5`) acrescentou adendos e substituição de orçamento, eventos pelo outbox com relay para `os-inbound.fifo` (ordem por OS, backoff por evento), consumo de `billing-os-events.fifo`, avisos por WhatsApp (Evolution), autenticação JWT EdDSA, login de serviço para chamar Registry e OS, estorno/alerta na compensação (CR-010) e o gate de cobertura de 80%. A evidência da última execução está em "Verificar o build".

## Missão e limites

O Billing será responsável pelo ciclo de vida do orçamento e pelo registro/estado dos pagamentos. Deve manter esses dados no próprio serviço e referenciar recursos de outros serviços por identificadores, sem dependências de banco compartilhado.

Não é responsabilidade deste serviço manter ordens de serviço, catálogo de clientes/veículos/peças, estoque, movimentos de estoque ou entrega de veículos. O UUID da OS é uma referência externa sem FK; o Billing não atualiza seu estado.

## Fundação implementada

O domínio permanece puro. Os serviços de aplicação são beans CDI com constructor injection; operações de escrita usam `@Transactional`. Adapters JPA implementam os ports de orçamento, pagamento e outbox. O outbox e a confirmação do pagamento participam da mesma transação PostgreSQL.

| Etapa | Situação |
|---|---|
| T4 — persistência/outbox | Implementada: migrations Flyway próprias (hoje V1–V10), entidades e adapters JPA; testes Quarkus com PostgreSQL 16 DevServices. |
| T5 — REST | Implementada: orçamento, pagamento manual e Mercado Pago em `/api/v4`, DTOs validados, RFC 7807 para erros de domínio/validação e testes REST Assured. |
| T6 — runtime local | Implementada: Dockerfile fast-jar Java 17 e Compose isolado com Billing + PostgreSQL 16. |
| T10 — Mercado Pago | Implementada em `feature/mercado-pago`: Orders API com QR dinâmico, webhook, sincronização, simulação, QR PNG e consultas somente leitura de POS/loja. |
| T8 — quality gates | Gate de cobertura de 80% implementado (`billing-coverage`); Sonar pendente. |
| T9 — Evolution | Implementada na onda 5: avisos por WhatsApp, testados só com cliente simulado. |

| Tecnologia | Configuração atual |
|---|---|
| Java | 17 |
| Quarkus | 3.36.0 |
| Build | Maven multi-módulo; Maven Wrapper 3.3.4 com Maven 3.9.15 |
| Persistência | PostgreSQL 16, Hibernate ORM/Panache e Flyway V1–V10 |
| Integração de pagamento | Mercado Pago Orders API (`/v1/orders`), QR dinâmico, webhook e gateway `fake` para testes |
| Runtime local | Docker Compose: Billing API na porta 8083 e banco na 5435 |
| CI | `./mvnw -B -ntp verify` em push de `main`/`feature/**` e pull requests para `main` |

As versões seguem os padrões verificados nos repositórios Mekano Supplies e Registry.

## Endpoints de negócio

Base local: `http://localhost:8083/api/v4`.

| Método | Rota | Acesso |
|---|---|---|
| `POST` | `/orcamentos` | Exige JWT (perfil por rota) |
| `GET` | `/orcamentos/{orcamentoUuid}` | Exige JWT (perfil por rota); UUID interno do orçamento |
| `POST` | `/orcamentos/{orcamentoUuid}/aprovar` | Exige JWT (perfil por rota), por UUID interno do orçamento |
| `POST` | `/orcamentos/{orcamentoUuid}/reprovar` | Exige JWT (perfil por rota), por UUID interno do orçamento |
| `POST` | `/pagamentos` | Exige JWT (perfil por rota) |
| `GET` | `/pagamentos/{pagamentoUuid}` | Exige JWT (perfil por rota); UUID interno do pagamento |
| `POST` | `/pagamentos/{pagamentoUuid}/confirmar` | Exige JWT (perfil por rota); registro manual |
| `POST` | `/mercado-pago/pedidos` | Exige JWT (perfil por rota); idempotente por orçamento (informe `orcamentoUuid` ou `ordemServicoUuid`) |
| `GET` | `/mercado-pago/pedidos/{pedidoUuid}` | Exige JWT (perfil por rota); UUID interno do pedido |
| `GET` | `/mercado-pago/pedidos?ordemServicoUuid=...` | Exige JWT (perfil por rota); UUID da OS no serviço de OS |
| `GET` | `/mercado-pago/pedidos/{pedidoUuid}/qrcode.png` | Exige JWT (perfil por rota); PNG do QR |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/sincronizar` | Exige JWT (perfil por rota) |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/tentar-novamente` | Exige JWT (perfil por rota) |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/cancelar` | Exige JWT (perfil por rota) |
| `POST` | `/mercado-pago/pedidos/{pedidoUuid}/simular-pagamento` | JWT (administrador); só com gateway `fake`/dev/test |
| `POST` | `/mercado-pago/webhooks` | Público; notificação do Mercado Pago |
| `GET` | `/mercado-pago/pos`, `/mercado-pago/lojas`, `/mercado-pago/configuracao` | Exige JWT (administrador); listagem somente leitura |

Erros de domínio e validação retornam `application/problem+json` (entrada inválida `400`, conflito de estado `409`; o Billing não devolve `422`, ADR-004). Os endpoints exigem JWT EdDSA válido (`iss`/`aud` `mekano-api`) e o perfil da rota, conforme `specs/SECURITY.md` §2; a regra efetiva de cada rota está nas anotações do recurso (Swagger em `/q/swagger-ui`). O webhook do Mercado Pago é público e validado pela assinatura `x-signature`; `orderId` ausente retorna `401` antes de qualquer validação, e o `ts` fora da janela `MERCADO_PAGO_WEBHOOK_TOLERANCIA` é recusado. Também há adendos (`POST /orcamentos/{uuid}/adendos`) e reprovação com motivo (`POST /orcamentos/{uuid}/reprovar`), documentados no Swagger e na coleção Postman. Ver [arquitetura](docs/01-arquitetura.md) e [operação](docs/06-operacao-local.md).

## Roadmap

O sequenciamento detalhado, dependências e critérios de aceite estão em [`docs/02-plano-de-tarefas.md`](docs/02-plano-de-tarefas.md).

1. `start`: bootstrap e documentação desta branch.
2. `feature/billing-foundation`: POMs, wrapper, skeleton Quarkus e CI de build (fundação implementada).
3. Domínio implementado em `feature/billing-domain`.
4. `feature/billing-use-cases`: casos de uso implementados.
5. T4–T6 (`feature/entities-resources-databases`): persistência/outbox, REST e runtime local implementados juntos nesta branch; os nomes planejados das etapas estão descritos no plano.
6. `feature/billing-acceptance-docs` (T7): cenários BDD em [`docs/07-aceitacao-bdd.md`](docs/07-aceitacao-bdd.md) e coleção Postman em [`docs/postman/`](docs/postman/) implementados.
7. `feature/billing-quality-gates` (T8): relatório agregado e gate de cobertura de 80% implementados; Sonar pendente.
8. `feature/billing-evolution-whatsapp` (T9): avisos por WhatsApp pela Evolution implementados na onda 5.
9. T10 — Mercado Pago (`feature/mercado-pago`): Orders API com QR dinâmico, webhook, sincronização, simulação e QR PNG implementados; integração automática via OS/broker pendente. Ver [`docs/08-integracao-mercado-pago.md`](docs/08-integracao-mercado-pago.md).

## Verificar o build

Com Java 17 e Docker disponíveis, valide todos os módulos com `.\mvnw.cmd -B -ntp verify` no Windows ou `./mvnw -B -ntp verify` em Linux/macOS. Os testes de integração usam PostgreSQL 16 via DevServices. Para subir o runtime local, execute `docker compose up -d --build`; sem `.env`, o Compose usa `billing-db`/`billing-api` com `QUARKUS_PROFILE=prod` e gateway `mercado-pago` sem simulação. Para testar o fluxo de pagamento localmente sem credenciais, crie `.env` a partir de `.env.example` (que define `MERCADO_PAGO_GATEWAY=fake` e habilita a simulação). O usuário e a senha do banco têm default `mekano`/`mekano` para desenvolvimento local. As variáveis de ambiente das integrações (mensageria, login de serviço, JWT, Evolution) estão em `.env.example` e em [`docs/06-operacao-local.md`](docs/06-operacao-local.md). Instruções completas estão em [`docs/06-operacao-local.md`](docs/06-operacao-local.md) e em [`docs/08-integracao-mercado-pago.md`](docs/08-integracao-mercado-pago.md).

**Evidência da última execução de `./mvnw verify` (BUILD SUCCESS):** 305 testes verdes (domínio 41, aplicação 124, infraestrutura 41, REST 99, dos quais 33 cenários BDD). O módulo `billing-coverage` agrega o JaCoCo dos quatro módulos e o gate de 80% (instruções e linhas) passou: global 90,7% de instruções e 91,8% de linhas; `PedidoPagamentoService` 97,9% / 99,0%. Relatório em `billing-coverage/target/site/jacoco/index.html`. Nessa execução o PostgreSQL veio de um Postgres embarcado (zonky) em vez do DevServices, por ausência de Docker, com `QUARKUS_DATASOURCE_DEVSERVICES_ENABLED=false` e `QUARKUS_DATASOURCE_JDBC_URL` apontando para ele; o CI usa o DevServices normalmente.

O projeto segue um fluxo acadêmico resetável, sem produção. `docker compose down -v` apaga permanentemente o volume local próprio do Billing; não deve ser executado contra recursos compartilhados ou ambientes externos.

## Testes BDD (RN-054)

Os cenários em Gherkin (português) ficam em [`billing-rest/src/test/resources/features`](billing-rest/src/test/resources/features) e rodam com Cucumber + JUnit dentro da aplicação Quarkus, como parte do `verify`. A API REST, a autenticação JWT, o consumidor da fila, o outbox, os jobs e o PostgreSQL são os reais; Mercado Pago, SQS, serviço de OS, Registry e Evolution (WhatsApp) são simulados, sem rede externa.

```bash
./mvnw -B -ntp verify                                                   # tudo, com Docker (DevServices)
./mvnw -B -ntp verify -pl billing-rest -am -Dtest=BddTest -Dsurefire.failIfNoSpecifiedTests=false   # só o BDD
```

O relatório HTML sai em `billing-rest/target/cucumber-reports/cucumber.html` e o CI do pull request o publica no artefato `cucumber-report`. Cada cenário tem a tag da regra que verifica (todos têm também `@RN-054`).

**Fluxo completo de orçamento e pagamento no Billing** ([`01-fluxo-completo.feature`](billing-rest/src/test/resources/features/01-fluxo-completo.feature))

- Do diagnóstico concluído ao pagamento confirmado pelo Mercado Pago (RN-016, RN-022, RN-027, RN-028, RN-029)
- Reentrega do mesmo evento da fila não duplica o orçamento (RN-029)

**Orçamento** ([`02-orcamento.feature`](billing-rest/src/test/resources/features/02-orcamento.feature))

- Orçamento criado manualmente obtém o cliente da OS para o aviso (RN-016, RN-028)
- Orçamento sem aprovação expira em 72 horas (RN-017, RN-028)
- Segundo orçamento para a OS com orçamento vigente é recusado (RN-018)
- Orçamento para OS inexistente é recusado (RN-018)
- Novo orçamento é aceito depois de uma reprovação (RN-018, RN-019)
- Reprovação sem motivo (RN-019)
- Reprovação com motivo (RN-019)
- Item com valor unitário zero é recusado (RN-021)
- Orçamento substituído por recusa de reserva não cancela a OS (RN-018, RN-043)

**Adendo de orçamento** ([`03-adendo.feature`](billing-rest/src/test/resources/features/03-adendo.feature))

- Adendo aprovado gera cobrança só do valor adicional (RN-020, RN-059)
- Entrega não é liberada enquanto houver adendo aprovado sem pagamento (RN-020, RN-059)
- Adendo recusado não afeta o orçamento original (RN-020, RN-059)
- Adendo não aprovado expira em 72 horas (RN-020, RN-059)
- Cliente não pode emitir adendo (RN-020, RN-059)
- Adendo devolvido a pendente por recusa de reserva tem o prazo recomeçado (RN-020, RN-059, RN-043)

**Pagamento pelo Mercado Pago e pela recepção** ([`04-pagamento.feature`](billing-rest/src/test/resources/features/04-pagamento.feature))

- Pagamento em análise não libera a entrega (RN-022)
- Pagamento manual confirmado pela recepção libera a entrega (RN-022)
- Webhook repetido conta um único pagamento (RN-022, RN-023)
- Pagamento pelo QR depois do pagamento manual é estornado (RN-023)
- Pagamento manual depois do pagamento pelo QR é recusado (RN-023)
- Pagamento recusado ou expirado (2 exemplos) bloqueia a entrega, avisa a recepção e permite nova cobrança (RN-024, RN-025)
- Estorno informado pelo Mercado Pago bloqueia a entrega até novo pagamento (RN-026, RN-025)
- Webhook sem assinatura, com assinatura inválida ou antiga (3 exemplos) é recusado (RN-027)

**Falha na cobrança e cancelamento da OS** ([`05-falha-e-cancelamento.feature`](billing-rest/src/test/resources/features/05-falha-e-cancelamento.feature))

- Mercado Pago indisponível na cobrança automática (RN-014)
- OS finalizada sem orçamento aprovado (RN-014)
- OS cancelada depois do pagamento pelo QR estorna no Mercado Pago (RN-004, RN-026)
- OS cancelada depois do pagamento manual pede estorno à recepção (RN-004, RN-026)
- OS cancelada com cobrança em aberto cancela o pedido (RN-004)

Fora do escopo desta suíte: o que acontece na OS depois dos eventos (cancelar, liberar ou recusar a entrega), a Orders API real do Mercado Pago, SQS/SNS reais (filtros, ordem FIFO, reentrega) e a falha e o reenvio dos avisos por WhatsApp (RN-028, coberta por testes unitários).

## Infraestrutura e Deploy (AWS / EKS)

A infraestrutura e o deploy são separados em stacks independentes integrados à infra compartilhada (VPC e EKS descobertos via `data` sources) e aos recursos de mensageria do `Mekano-OS-Service-API` (`os-events.fifo` e `os-inbound.fifo`), seguindo o padrão do ecossistema Mekano:

| Diretório | Escopo | Execução |
|---|---|---|
| `terraform/database/` | RDS PostgreSQL 16 exclusivo (`mekano_billing`), SG, Subnet Group e Secrets Manager (`mekano/<env>/mekano-billing-service/db`) | Manual ou via [infra-database.yml](.github/workflows/infra-database.yml) |
| `terraform/app/` | Fila SQS FIFO (`billing-os-events.fifo` + DLQ), assinatura em `os-events.fifo` (filtro `DiagnosticoFinalizado`, `OSFinalizada`, `OSCancelada`, `RefazerOrcamentoSolicitado`) e IAM Role (IRSA com envio para `os-inbound.fifo`) | Automático no [cd.yml](.github/workflows/cd.yml) |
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
aws eks update-kubeconfig --name mekano-eks --region us-east-1
kubectl apply -k ../../k8s/overlays/prod
```

### Secrets e Variables no GitHub Actions

O job `deploy-k8s` do [cd.yml](.github/workflows/cd.yml) **falha com mensagem clara** (passo "Validar pré-requisitos do deploy") se algum valor obrigatório estiver ausente ou com placeholder `REPLACE_WITH_*`; ele não sobe o serviço com o `ConfigMap` de exemplo.

- **Secrets (obrigatórios):** `GHCR_PULL_TOKEN` (PAT com `read:packages`), `BILLING_SERVICE_SECRET` (segredo do login de serviço do Billing, RN-046) e `EVOLUTION_API_KEY` (avisos por WhatsApp, RN-028). Com `MERCADO_PAGO_GATEWAY=mercado-pago` (padrão), `MERCADO_PAGO_ACCESS_TOKEN` e `MERCADO_PAGO_WEBHOOK_SECRET` também são obrigatórios (sem o segredo do webhook toda notificação recebe `401`). Os quatro últimos vão para o `Secret` `mekano-billing-service-secret`.
- **Variables (obrigatórias, gravadas no `ConfigMap`):** `REGISTRY_API_URL`, `OS_API_URL`, `AUTH_API_URL`, `JWT_PUBLIC_KEY` (chave pública Ed25519 em PEM ou Base64; não é segredo), `EVOLUTION_API_URL` e `BILLING_NUMERO_RECEPCAO` (número da recepção que recebe os alertas).
- **Variable obrigatória com `MERCADO_PAGO_GATEWAY=mercado-pago` (padrão):** `MERCADO_PAGO_EXTERNAL_POS_ID` (POS existente na conta do Mercado Pago).
- **Vindos do Terraform (`terraform/app`, sem configuração manual):** `BILLING_OS_EVENTS_QUEUE_URL` (`sqs_inbound_queue_url`), `BILLING_OS_EVENTS_DLQ_URL` (`sqs_inbound_dlq_url`, destino das mensagens inválidas; a role IRSA tem `sqs:SendMessage` nela), `OS_INBOUND_QUEUE_URL` e a role IRSA (`irsa_role_arn`).
- **Variables (opcionais):** `AWS_ROLE_ARN` (OIDC, necessária ao job), `AWS_REGION`, `VPC_NAME`, `EKS_CLUSTER_NAME`, `K8S_NAMESPACE`, `TF_STATE_BUCKET`, `GHCR_PULL_USER`, `MERCADO_PAGO_GATEWAY`, `MERCADO_PAGO_PERMITIR_SIMULACAO`, `MERCADO_PAGO_USER_ID`, `MERCADO_PAGO_NOTIFICATION_URL`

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
