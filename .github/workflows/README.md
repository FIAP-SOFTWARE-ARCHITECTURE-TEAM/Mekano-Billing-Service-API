# Workflows do Billing

O workflow [`ci.yml`](ci.yml) executa `./mvnw -B -ntp verify` com Java 17 em pushes para `main` e `feature/**`, e em pull requests para `main`. Ele valida compilação e empacotamento dos módulos; não executa testes funcionais nem gates de cobertura, Sonar ou Newman.

Os gates adicionais de qualidade e testes planejados estão em [`../../docs/04-testes-e-qualidade.md`](../../docs/04-testes-e-qualidade.md); a sequência completa está em [`../../docs/02-plano-de-tarefas.md`](../../docs/02-plano-de-tarefas.md).
