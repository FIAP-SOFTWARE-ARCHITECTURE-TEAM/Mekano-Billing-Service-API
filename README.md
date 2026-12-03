# Mekano Billing Service API

Serviço de **orçamentos e faturamento/pagamentos** do Mekano. A fundação Java/Maven/Quarkus está configurada em quatro módulos seguindo Clean Architecture. O domínio e os casos de uso centrais estão implementados.

> **Estado atual:** domínio e camada de aplicação implementam criação/consulta e decisão de orçamento, início/consulta/confirmação de pagamento, idempotência e contrato de registro de evento em outbox. T3 mantém serviços Java testáveis por constructor injection e testes de aplicação, sem registro CDI nem `@Transactional`: beans/wiring CDI e transações efetivas serão ativados junto aos adaptadores reais de persistência/outbox em T4. Portanto, a aplicação REST Quarkus ainda não inicia esses casos de uso. Migrations, endpoints de negócio, testes de integração, runtime Docker e integração Evolution também não estão implementados.

## Missão e limites

O Billing será responsável pelo ciclo de vida do orçamento e pelo registro/estado dos pagamentos. Deve manter esses dados no próprio serviço e referenciar recursos de outros serviços por identificadores, sem dependências de banco compartilhado.

Não é responsabilidade deste serviço manter ordens de serviço, catálogo de clientes/veículos/peças, estoque, movimentos de estoque ou entrega de veículos. As integrações e contratos serão definidos nas etapas futuras; nada disso está implementado nesta branch.

## Fundação implementada

A estrutura segue Clean Architecture em quatro módulos Maven: `billing-domain`, `billing-application`, `billing-infrastructure` e `billing-rest`. As dependências entre módulos são direcionadas para dentro: application e infrastructure dependem de domain; rest depende de application e infrastructure. O módulo domain não depende de frameworks e contém modelos, regras, portas de saída e eventos. A aplicação implementa a orquestração dos casos de uso sem consultar serviços externos nem publicar em broker; o registro do evento de confirmação é delegado ao port de outbox. Em T3 os serviços são classes Java testáveis, mas ainda não são beans CDI e não têm transações ativas; o wiring CDI e a transação efetiva aguardam os adaptadores reais de T4. Por isso, a aplicação REST Quarkus ainda não inicia esses casos de uso. Persistência, API funcional e integrações externas permanecem para etapas posteriores.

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
3. Domínio implementado em `feature/billing-domain`.
4. Casos de uso implementados em `feature/billing-use-cases`; persistência/outbox concreto, API e runtime local seguem nas etapas seguintes do plano.
5. Documentação de aceitação e testes/gates de qualidade, incluindo cobertura-alvo de 80%.
6. Integração de saída WhatsApp via Evolution somente na etapa final, depois do core e dos testes BDD/Postman.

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
