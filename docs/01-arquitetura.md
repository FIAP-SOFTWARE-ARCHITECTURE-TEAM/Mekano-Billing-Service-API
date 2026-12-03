# Arquitetura — Mekano Billing Service API

> A topologia Maven, o domínio financeiro e os casos de uso centrais estão implementados. Os serviços de T3 são classes Java testáveis por constructor injection, não beans CDI; o wiring CDI e transações efetivas ficam para T4, junto aos adaptadores reais. Assim, a aplicação REST Quarkus ainda não inicia estes casos de uso.

## Camadas e dependências

A estrutura Maven segue Clean Architecture, alinhada aos serviços irmãos do Mekano:

```text
billing-rest (aplicação Quarkus, recursos e DTOs)
  ├── billing-application (casos de uso e orquestração)
  ├── billing-infrastructure (JPA, Flyway, repositórios e adaptadores)
  └── billing-domain (modelo, regras, value objects, portas e eventos)

billing-application ──> billing-domain
billing-infrastructure ──> billing-domain
billing-rest ──> módulos de aplicação/infraestrutura
```

As dependências de módulos implementadas são `billing-application -> billing-domain`, `billing-infrastructure -> billing-domain` e `billing-rest -> billing-application + billing-infrastructure`. O domínio não tem dependências de framework e contém modelos, value objects financeiros, regras de estado, portas de saída para repositórios e registro de evento em outbox. A aplicação contém:

- `OrcamentoService`: criação a partir de snapshots de itens, consulta por UUID, aprovação/reprovação idempotentes e recusa de transições após o vencimento.
- `PagamentoService`: início de pagamento somente para orçamento aprovado usando o total do próprio agregado, consulta e confirmação idempotente por referência externa.
- `PagamentoConfirmadoOutboxPort`: contrato puro para registrar o evento na mesma transação lógica da confirmação; nenhuma publicação em broker ocorre nesta etapa.

Os casos de uso não consultam OS, cliente ou catálogo e não alteram status de OS. Não há adaptadores de persistência/outbox, recursos REST ou configuração de banco; esses itens permanecem nas etapas próprias.

## Ownership e persistência

- Banco PostgreSQL próprio do Billing; nenhuma tabela compartilhada.
- Migrations Flyway começam em `V1` no histórico deste repositório.
- Não criar FKs entre serviços. Referenciar OS/cliente por identificadores externos quando o contrato de negócio exigir.
- Orçamentos, itens, pagamentos e outbox são as entidades iniciais candidatas; ver [modelo de dados](03-modelo-de-dados.md).

## Stack de referência

Java 17, Quarkus 3.36.0, Maven 3.9.15 (Wrapper 3.3.4), MapStruct 1.6.3, Lombok 1.18.46 e Jandex 3.5.3 estão configurados conforme os padrões atuais dos repositórios irmãos. PostgreSQL 16, Flyway e Hibernate ORM/Panache continuam sendo referências futuras e ainda não estão configurados.

## Comunicação externa

A Evolution API será avaliada como adaptador de saída de WhatsApp somente em `feature/billing-evolution-whatsapp`. O core não deve depender diretamente de Evolution. Não há neste plano implementação de webhook de resposta.

## Observabilidade, segurança e transações

Os writes da aplicação ainda não têm `@Transactional`: sem beans CDI e runtime de persistência, a anotação poderia sugerir uma transação que não existe. Os serviços continuam instanciáveis diretamente e cobertos por testes Mockito. Em T4, com adaptadores reais, serão ativados os beans CDI e as transações efetivas para garantir a atomicidade entre gravação de pagamento e outbox. Logs estruturados usam apenas identificadores de domínio, sem dados pessoais ou referências externas de pagamento.
