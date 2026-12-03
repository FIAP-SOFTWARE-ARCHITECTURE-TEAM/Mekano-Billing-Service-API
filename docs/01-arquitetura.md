# Arquitetura — Mekano Billing Service API

> A topologia Maven e o domínio financeiro estão implementados. Casos de uso, persistência e endpoints continuam planejados.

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

As dependências de módulos implementadas são `billing-application -> billing-domain`, `billing-infrastructure -> billing-domain` e `billing-rest -> billing-application + billing-infrastructure`. O domínio não tem dependências de framework e contém os modelos de orçamento e pagamento, value objects financeiros, regras de estado e evento de pagamento confirmado. Não há casos de uso, adaptadores, recursos REST ou configuração de persistência; portas e transações serão detalhadas nas etapas correspondentes.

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

Os detalhes de transações, logging sem credenciais/PII, configurações por ambiente e resiliência serão definidos junto das implementações de negócio e integração. A fundação atual não implementa esses comportamentos.
