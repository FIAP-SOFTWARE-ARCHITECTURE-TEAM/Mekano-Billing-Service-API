# Mekano Billing Service API

Serviço de **orçamentos e faturamento/pagamentos** do Mekano. A fundação Java/Maven/Quarkus está configurada em quatro módulos seguindo Clean Architecture; as funcionalidades de negócio seguem planejadas para etapas posteriores.

> **Estado atual:** os quatro módulos Maven compilam e o domínio financeiro tem modelos e testes unitários puros. O `billing-rest` ainda empacota uma aplicação Quarkus mínima, sem endpoints; não existem casos de uso, persistência/migrations, API de negócio, testes de integração, runtime Docker nem integração Evolution.

## Missão e limites

O Billing será responsável pelo ciclo de vida do orçamento e pelo registro/estado dos pagamentos. Deve manter esses dados no próprio serviço e referenciar recursos de outros serviços por identificadores, sem dependências de banco compartilhado.

Não é responsabilidade deste serviço manter ordens de serviço, catálogo de clientes/veículos/peças, estoque, movimentos de estoque ou entrega de veículos. As integrações e contratos serão definidos nas etapas futuras; nada disso está implementado nesta branch.

## Fundação implementada

A estrutura segue Clean Architecture em quatro módulos Maven: `billing-domain`, `billing-application`, `billing-infrastructure` e `billing-rest`. As dependências entre módulos são direcionadas para dentro: application e infrastructure dependem de domain; rest depende de application e infrastructure. O módulo domain não depende de frameworks e contém modelos e regras de negócio; application, infrastructure e REST ainda não implementam funcionalidades de negócio ou persistência.

| Tecnologia | Configuração atual |
|---|---|
| Java | 17 |
| Quarkus | 3.36.0 |
| Build | Maven multi-módulo; Maven Wrapper 3.3.4 com Maven 3.9.15 |
| CI | `./mvnw -B -ntp verify` em push de `main`/`feature/**` e pull requests para `main` |

As versões seguem os padrões verificados nos repositórios Mekano Supplies e Registry.

## Roadmap

O sequenciamento detalhado, dependências e critérios de aceite estão em [`docs/02-plano-de-tarefas.md`](docs/02-plano-de-tarefas.md).

1. `start`: bootstrap e documentação desta branch.
2. `feature/billing-foundation`: POMs, wrapper, skeleton Quarkus e CI de build (fundação implementada).
3. Domínio implementado em `feature/billing-domain`; casos de uso, persistência/outbox, API e runtime local seguem nas etapas seguintes do plano.
4. Documentação de aceitação e testes/gates de qualidade, incluindo cobertura-alvo de 80%.
5. Integração de saída WhatsApp via Evolution somente na etapa final, depois do core e dos testes BDD/Postman.

## Verificar o build

Com Java 17 instalado, valide todos os módulos com `.\mvnw.cmd -B -ntp verify` no Windows ou `./mvnw -B -ntp verify` em Linux/macOS. Isso verifica compilação e empacotamento; ainda não inicia um serviço funcional. Pré-requisitos e operação futura estão descritos em [`docs/06-operacao-local.md`](docs/06-operacao-local.md).

O projeto segue um fluxo acadêmico resetável, sem produção. Quando houver um Compose local próprio, `docker compose down -v` apagará os volumes locais do projeto e será uma operação destrutiva; não deve ser executado contra recursos compartilhados ou ambientes externos.

## Documentação

- [Índice de documentos](docs/README.md)
- [Escopo e limites](docs/00-escopo.md)
- [Arquitetura planejada](docs/01-arquitetura.md)
- [Plano de execução e branches](docs/02-plano-de-tarefas.md)
- [Modelo de dados e migrations planejadas](docs/03-modelo-de-dados.md)
- [Testes e qualidade](docs/04-testes-e-qualidade.md)
- [Guia independente da Evolution API](docs/05-evolution-whatsapp.md)
- [Operação local planejada](docs/06-operacao-local.md)
- [Estado do workflow](.github/workflows/README.md)
