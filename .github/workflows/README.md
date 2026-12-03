# Workflows do Billing

Nesta branch não há workflow CI executável: o repositório ainda não tem Maven, aplicação ou testes para executar. Um workflow que faça build neste estado seria inválido, e um workflow vazio/no-op poderia sugerir gates inexistentes.

A configuração CI será introduzida na etapa `feature/billing-quality-gates`, depois que o código, testes e runtime necessário existirem. Os gates planejados estão em [`../../docs/04-testes-e-qualidade.md`](../../docs/04-testes-e-qualidade.md) e a sequência completa em [`../../docs/02-plano-de-tarefas.md`](../../docs/02-plano-de-tarefas.md).
