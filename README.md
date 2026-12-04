# Mekano Billing Service API

Serviço de **orçamentos e faturamento/pagamentos** do Mekano. A fundação Java/Maven/Quarkus está configurada em quatro módulos seguindo Clean Architecture. O domínio e os casos de uso centrais estão implementados.

> **Estado atual:** T4–T6 estão implementadas nesta branch única `feature/entities-resources-databases`: persistência PostgreSQL/Flyway e outbox transacional, API REST `/api/v4` e runtime local Docker Compose. A confirmação de pagamento é um registro manual autorizado, não uma verificação automática por gateway. O evento fica no outbox como JSON persistente; não há broker, webhook ou atualização do status da OS. Pagamentos exigem JWT validado e papel `admin` ou `financeiro`; a chave pública e o contrato do emissor precisam ser fornecidos pelo ambiente consumidor — não há usuário/identity de desenvolvimento embutido. BDD/Postman, Sonar/gate de cobertura e Evolution permanecem pendentes (T7–T9).

## Missão e limites

O Billing será responsável pelo ciclo de vida do orçamento e pelo registro/estado dos pagamentos. Deve manter esses dados no próprio serviço e referenciar recursos de outros serviços por identificadores, sem dependências de banco compartilhado.

Não é responsabilidade deste serviço manter ordens de serviço, catálogo de clientes/veículos/peças, estoque, movimentos de estoque ou entrega de veículos. O UUID da OS é uma referência externa sem FK; o Billing não atualiza seu estado.

## Fundação implementada

O domínio permanece puro. Os serviços de aplicação são beans CDI com constructor injection; operações de escrita usam `@Transactional`. Adapters JPA implementam os ports de orçamento, pagamento e outbox. O outbox e a confirmação do pagamento participam da mesma transação PostgreSQL.

| Etapa | Situação nesta branch |
|---|---|
| T4 — persistência/outbox | Implementada: migrations Flyway próprias V1–V4, entidades e adapters JPA; testes Quarkus com PostgreSQL 16 DevServices. |
| T5 — REST | Implementada: orçamento e pagamento em `/api/v4`, DTOs validados, RFC 7807 para erros de domínio/validação e testes REST Assured. |
| T6 — runtime local | Implementada: Dockerfile fast-jar Java 17 e Compose isolado com Billing + PostgreSQL 16. |

| Tecnologia | Configuração atual |
|---|---|
| Java | 17 |
| Quarkus | 3.36.0 |
| Build | Maven multi-módulo; Maven Wrapper 3.3.4 com Maven 3.9.15 |
| Persistência | PostgreSQL 16, Hibernate ORM/Panache e Flyway V1–V4 |
| Runtime local | Docker Compose: Billing API na porta 8083 e banco na 5435 |
| CI | `./mvnw -B -ntp verify` em push de `main`/`feature/**` e pull requests para `main` |

As versões seguem os padrões verificados nos repositórios Mekano Supplies e Registry.

## Endpoints de negócio

Base local: `http://localhost:8083/api/v4`.

| Método | Rota | Acesso |
|---|---|---|
| `POST` | `/orcamentos` | Público |
| `GET` | `/orcamentos/{uuid}` | Público |
| `POST` | `/orcamentos/{uuid}/aprovar` | Público por UUID (D20) |
| `POST` | `/orcamentos/{uuid}/reprovar` | Público por UUID (D20) |
| `POST` | `/pagamentos` | Papéis `admin` ou `financeiro` |
| `GET` | `/pagamentos/{uuid}` | Papéis `admin` ou `financeiro` |
| `POST` | `/pagamentos/{uuid}/confirmar` | Papéis `admin` ou `financeiro`; registro manual |

Erros de domínio e validação retornam `application/problem+json`. A chave pública JWT é fornecida pelo ambiente, não incluída no repositório. Ver [arquitetura](docs/01-arquitetura.md) e [operação](docs/06-operacao-local.md) para a decisão de segurança.

## Roadmap

O sequenciamento detalhado, dependências e critérios de aceite estão em [`docs/02-plano-de-tarefas.md`](docs/02-plano-de-tarefas.md).

1. `start`: bootstrap e documentação desta branch.
2. `feature/billing-foundation`: POMs, wrapper, skeleton Quarkus e CI de build (fundação implementada).
3. Domínio implementado em `feature/billing-domain`.
4. `feature/billing-use-cases`: casos de uso implementados.
5. T4–T6 (`feature/entities-resources-databases`): persistência/outbox, REST e runtime local implementados juntos nesta branch; os nomes planejados das etapas estão descritos no plano.
6. `feature/billing-acceptance-docs` (T7): BDD/Postman e documentação de aceitação pendentes.
7. `feature/billing-quality-gates` (T8): suíte de aceitação, relatório e gate de cobertura de 80% pendentes.
8. `feature/billing-evolution-whatsapp` (T9): Evolution continua pendente e só começa após os gates.

## Verificar o build

Com Java 17 e Docker disponíveis, valide todos os módulos com `.\mvnw.cmd -B -ntp verify` no Windows ou `./mvnw -B -ntp verify` em Linux/macOS. Os testes de integração usam PostgreSQL 16 via DevServices. Para subir o runtime local, primeiro copie `.env.example` para `.env` e forneça a chave pública confiável do emissor JWT no caminho configurado em `BILLING_JWT_PUBLIC_KEY_FILE` (padrão `./secrets/billing-public-key.pem`); o arquivo precisa existir no host. Só então execute `docker compose up -d --build`. O usuário e a senha do banco têm default `mekano`/`mekano` para desenvolvimento local e podem ser sobrescritos no `.env`. O arquivo `.env` e a chave JWT são requisitos para subir a API; a chave pública confiável também é necessária para validar os JWTs usados na autenticação. Instruções completas estão em [`docs/06-operacao-local.md`](docs/06-operacao-local.md).

O projeto segue um fluxo acadêmico resetável, sem produção. `docker compose down -v` apaga permanentemente o volume local próprio do Billing; não deve ser executado contra recursos compartilhados ou ambientes externos.

## Documentação

- [Índice de documentos](docs/README.md)
- [Escopo e limites](docs/00-escopo.md)
- [Arquitetura](docs/01-arquitetura.md)
- [Plano de execução e branches](docs/02-plano-de-tarefas.md)
- [Modelo de dados e migrations](docs/03-modelo-de-dados.md)
- [Testes e qualidade](docs/04-testes-e-qualidade.md)
- [Guia independente da Evolution API](docs/05-evolution-whatsapp.md)
- [Operação local](docs/06-operacao-local.md)
- [Estado do workflow](.github/workflows/README.md)
