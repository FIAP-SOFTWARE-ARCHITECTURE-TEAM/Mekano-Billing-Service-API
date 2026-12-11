# Documentação — Mekano Billing Service API

Índice do plano inicial do serviço de orçamentos e faturamento do Mekano.

> **Estado atual:** T4–T6 entregaram persistência/outbox, API REST `/api/v4` e runtime local; T7 adicionou cenários BDD e coleção Postman. A aplicação REST Quarkus inicia os casos de uso com adaptadores reais. A integração Mercado Pago (Orders API com QR dinâmico) foi adicionada como recurso novo em `/api/v4/mercado-pago`, sem alterar `/pagamentos`. Evolution e gates de cobertura continuam planejados (T8–T9).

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
| [`07-aceitacao-bdd.md`](07-aceitacao-bdd.md) | Cenários de aceitação BDD (Gherkin) |
| [`08-integracao-mercado-pago.md`](08-integracao-mercado-pago.md) | Orders API, QR dinâmico, webhook, simulação e configuração |
| [`ajustes-necessarios-integracao-Execution-Service.md`](ajustes-necessarios-integracao-Execution-Service.md) | Ajustes de eventos, outbox e infraestrutura para o Execution Service |
| [`postman/mekano-billing-service.postman_collection.json`](postman/mekano-billing-service.postman_collection.json) | Coleção Postman executável da API |
| [README do repositório](../README.md) | Resumo do serviço e status |
| [Estado do workflow](../.github/workflows/README.md) | CI atual de build e limites dos gates |

## Regras nesta etapa

- `start` é a branch de bootstrap; não criar `feature/start`.
- Nesta etapa de fundação, não implementar domínio financeiro, migrations, API de negócio ou envio Evolution.
- Não declarar como funcional qualquer componente apenas planejado.
- Cada etapa posterior deve ser entregue em sua branch e PR, sem commits diretos em `main`.
- O Billing planeja manter seu próprio banco e iniciar seu próprio histórico Flyway em V1.
