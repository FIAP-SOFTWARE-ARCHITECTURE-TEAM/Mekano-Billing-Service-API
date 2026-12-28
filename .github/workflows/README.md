# Workflows do Billing

| Workflow | Trigger | Escopo |
|---|---|---|
| [`ci.yml`](ci.yml) | Pull requests e push em `main` | Build Maven (`./mvnw -B -ntp verify`, com os cenários BDD e o artefato `cucumber-report`), Docker Compose local e testes funcionais com Newman e SonarCloud com quality gate (secret `SONAR_TOKEN`) |
| [`infra-database.yml`](infra-database.yml) | `workflow_dispatch` (`dev`, `hml`, `prod`; `plan`, `apply`, `destroy`) | Provisiona/atualiza o RDS PostgreSQL 16 exclusivo (`terraform/database`) e o Secret no AWS Secrets Manager |
| [`cd.yml`](cd.yml) | Push em `main` (ignorando `docs/**` e `*.md`) ou `workflow_dispatch` | Build & push da imagem para GHCR, `terraform apply` em `terraform/app` (SQS FIFO, assinatura SNS e IRSA) e deploy via Kustomize no EKS |

Os gates adicionais de qualidade e testes planejados estão em [`../../docs/04-testes-e-qualidade.md`](../../docs/04-testes-e-qualidade.md); a sequência completa está em [`../../docs/02-plano-de-tarefas.md`](../../docs/02-plano-de-tarefas.md).
