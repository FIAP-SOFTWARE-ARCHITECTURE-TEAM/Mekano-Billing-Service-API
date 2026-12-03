# Plano de execução — Mekano Billing Service API

As etapas são sequenciais e cada uma é entregue em sua própria branch com PR para `main`. Não fazer commits diretos em `main`. A branch inicial solicitada foi exatamente `start` (não `feature/start`). O estado registrado neste plano reflete a fundação implementada em `feature/billing-foundation`; as demais etapas seguem planejadas.

## Branches, objetivo e aceite

| Ordem | Branch | Objetivo | Critério de aceite principal |
|---:|---|---|---|
| 0 | `start` | README, `.gitignore`, índice e documentos de planejamento | Documentação coerente; status bootstrap-only explícito; links internos válidos. |
| 1 | `feature/billing-foundation` | POM multi-módulo, wrapper/configuração base e convenções | Implementado: módulos compilam, dependências seguem a direção arquitetural e README descreve fatos verificados. |
| 2 | `feature/billing-domain` | Modelos de orçamento/pagamento, value objects, regras e eventos | Implementado: domínio puro e testes unitários cobrem regras e invariantes; portas ficam para quando houver contrato de aplicação. |
| 3 | `feature/billing-use-cases` | Casos de uso e orquestração | Testes Mockito cobrem fluxos e falhas; transações e limites de responsabilidade definidos. |
| 4 | `feature/billing-persistence-outbox` | Entidades, repositórios, migrations próprias e outbox | Flyway aplica do zero; persistência/idempotência e outbox testadas em banco compatível. |
| 5 | `feature/billing-rest-api` | Recursos REST, DTOs, validação e contratos | Testes HTTP verificam fluxos e erros; OpenAPI e documentação de contratos coerentes. |
| 6 | `feature/billing-local-runtime` | Compose e execução local isolada | Configuração validada; serviço e banco locais iniciam; reset documentado sem afetar outros serviços. |
| 7 | `feature/billing-acceptance-docs` | Cenários BDD/Postman e documentação de aceitação | Coleção/cenários reproduzíveis contra o core; resultados e pré-requisitos documentados. |
| 8 | `feature/billing-quality-gates` | CI executável, suíte completa e gates de qualidade | `verify` verde; testes BDD/Postman previstos passam; cobertura mínima de 80% medida e aplicada. |
| 9 | `feature/billing-evolution-whatsapp` | Saída WhatsApp pela Evolution como adaptador externo | Somente iniciar após core, BDD/Postman e gates de 80% aprovados; testes isolam o client e falhas externas não quebram o core. |

## Dependências e regra de promoção

A ordem acima é também a cadeia de dependências entre PRs. Cada branch parte da etapa anterior integrada; correções retornam à branch apropriada antes de avançar. `feature/billing-evolution-whatsapp` é o último estágio: não antecipar cliente HTTP, configuração ou envio de mensagem para as etapas anteriores.

A integração de respostas recebidas por webhook fica fora do escopo atual, inclusive na etapa de Evolution, salvo decisão de escopo posterior documentada em novo plano.

## Situação da etapa atual

`feature/billing-domain` implementa os aggregates de orçamento e pagamento, os snapshots dos itens, os value objects `Dinheiro`/`Quantidade`, os estados e transições confirmados pelo monólito e o evento puro `PagamentoConfirmadoEvent`. A aprovação e a reprovação repetidas são idempotentes. O domínio não adiciona portas sem contrato necessário e não inclui autenticação, casos de uso, persistência, REST, migrations, banco ou Evolution.

### Etapa anterior — fundação

`feature/billing-foundation` adicionou o parent Maven, os quatro módulos, o Maven Wrapper, o skeleton Quarkus e CI de `verify`. Naquela etapa não havia domínio financeiro, persistência/migrations, API de negócio, testes funcionais, runtime Docker ou Evolution. O CI daquela etapa verificava somente o build.
