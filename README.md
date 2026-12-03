# Mekano Billing Service API

Serviço de **orçamentos e faturamento/pagamentos** do Mekano. Este repositório está na etapa inicial de bootstrap documental.

> **Estado atual:** somente documentação e arquivos de bootstrap. Ainda não há aplicação Java, módulos Maven, migrations, banco configurado, API, testes, runtime local, CI executável ou integração Evolution implementados.

## Missão e limites

O Billing será responsável pelo ciclo de vida do orçamento e pelo registro/estado dos pagamentos. Deve manter esses dados no próprio serviço e referenciar recursos de outros serviços por identificadores, sem dependências de banco compartilhado.

Não é responsabilidade deste serviço manter ordens de serviço, catálogo de clientes/veículos/peças, estoque, movimentos de estoque ou entrega de veículos. As integrações e contratos serão definidos nas etapas futuras; nada disso está implementado nesta branch.

## Arquitetura planejada

A referência dos serviços irmãos é Clean Architecture em quatro módulos Maven: `billing-domain`, `billing-application`, `billing-infrastructure` e `billing-rest`. O domínio não dependerá de framework; casos de uso dependerão de portas; persistência, recursos REST e integrações ficarão nas camadas externas. A topologia é proposta, não código presente.

| Referência | Plano |
|---|---|
| Java | 17 |
| Quarkus | 3.36.0 |
| Build | Maven multi-módulo com wrapper |
| Banco/migrations | PostgreSQL 16 e Flyway |
| Mapeamento e testes | MapStruct, Lombok, JUnit 5, Mockito, RestAssured e Postman/Newman conforme necessidade |

As versões são referência alinhada aos serviços Mekano; a configuração do Billing será criada e validada nas etapas de implementação.

## Roadmap

O sequenciamento detalhado, dependências e critérios de aceite estão em [`docs/02-plano-de-tarefas.md`](docs/02-plano-de-tarefas.md).

1. `start`: bootstrap e documentação desta branch.
2. Fundação, domínio, casos de uso, persistência/outbox, API e runtime local.
3. Documentação de aceitação e testes/gates de qualidade, incluindo cobertura-alvo de 80%.
4. Integração de saída WhatsApp via Evolution somente na etapa final, depois do core e dos testes BDD/Postman.

## Executar

Ainda não há aplicação ou ambiente local executável neste repositório. Pré-requisitos e operação futura estão descritos em [`docs/06-operacao-local.md`](docs/06-operacao-local.md). Não execute comandos de build ou compose até que as etapas correspondentes sejam implementadas.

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
