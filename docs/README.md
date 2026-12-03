# Documentação — Mekano Billing Service API

Índice do plano inicial do serviço de orçamentos e faturamento do Mekano.

> **Estado atual:** fundação Maven/Quarkus, domínio financeiro e casos de uso centrais implementados. Em T3, serviços e testes de aplicação existem, mas sem beans/wiring CDI ou transações efetivas; estes serão ativados junto aos adaptadores reais em T4. A aplicação REST Quarkus ainda não inicia esses casos de uso. Persistência/outbox concreta, API funcional, runtime Docker e Evolution continuam planejados.

## Navegação

| Documento | Conteúdo |
|---|---|
| [`00-escopo.md`](00-escopo.md) | Missão, responsabilidades, limites e estado atual |
| [`01-arquitetura.md`](01-arquitetura.md) | Módulos implementados e arquitetura planejada |
| [`02-plano-de-tarefas.md`](02-plano-de-tarefas.md) | Sequência de branches, dependências e critérios de aceite |
| [`03-modelo-de-dados.md`](03-modelo-de-dados.md) | Ownership, tabelas e migrations Billing propostas |
| [`04-testes-e-qualidade.md`](04-testes-e-qualidade.md) | Estratégia futura de testes e gates |
| [`05-evolution-whatsapp.md`](05-evolution-whatsapp.md) | Guia de referência para uma integração futura de saída WhatsApp |
| [`06-operacao-local.md`](06-operacao-local.md) | Estado atual e plano de execução local/resetável |
| [README do repositório](../README.md) | Resumo do serviço e status |
| [Estado do workflow](../.github/workflows/README.md) | CI atual de build e limites dos gates |

## Regras nesta etapa

- `start` é a branch de bootstrap; não criar `feature/start`.
- Nesta etapa de fundação, não implementar domínio financeiro, migrations, API de negócio ou envio Evolution.
- Não declarar como funcional qualquer componente apenas planejado.
- Cada etapa posterior deve ser entregue em sua branch e PR, sem commits diretos em `main`.
- O Billing planeja manter seu próprio banco e iniciar seu próprio histórico Flyway em V1.
