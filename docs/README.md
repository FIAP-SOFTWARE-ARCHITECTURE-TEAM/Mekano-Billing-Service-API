# Documentação — Mekano Billing Service API

Índice do plano inicial do serviço de orçamentos e faturamento do Mekano.

> **Estado desta branch (`start`):** bootstrap e documentação. Os componentes descritos como planejados ainda não foram implementados.

## Navegação

| Documento | Conteúdo |
|---|---|
| [`00-escopo.md`](00-escopo.md) | Missão, responsabilidades, limites e estado atual |
| [`01-arquitetura.md`](01-arquitetura.md) | Arquitetura de referência e módulos planejados |
| [`02-plano-de-tarefas.md`](02-plano-de-tarefas.md) | Sequência de branches, dependências e critérios de aceite |
| [`03-modelo-de-dados.md`](03-modelo-de-dados.md) | Ownership, tabelas e migrations Billing propostas |
| [`04-testes-e-qualidade.md`](04-testes-e-qualidade.md) | Estratégia futura de testes e gates |
| [`05-evolution-whatsapp.md`](05-evolution-whatsapp.md) | Guia de referência para uma integração futura de saída WhatsApp |
| [`06-operacao-local.md`](06-operacao-local.md) | Estado atual e plano de execução local/resetável |
| [README do repositório](../README.md) | Resumo do serviço e status |
| [Estado do workflow](../.github/workflows/README.md) | Por que ainda não existe CI executável |

## Regras nesta etapa

- `start` é a branch de bootstrap; não criar `feature/start`.
- Não implementar aplicação, migrations, API ou envio Evolution nesta etapa.
- Não declarar como funcional qualquer componente apenas planejado.
- Cada etapa posterior deve ser entregue em sua branch e PR, sem commits diretos em `main`.
- O Billing mantém seu próprio banco e inicia seu próprio histórico Flyway em V1.
