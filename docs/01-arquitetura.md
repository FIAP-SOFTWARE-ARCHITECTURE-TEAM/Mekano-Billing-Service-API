# Arquitetura planejada — Mekano Billing Service API

> Esta é uma arquitetura de referência para etapas futuras. Nesta branch não existem módulos ou código executável.

## Camadas e dependências

A referência é Clean Architecture, alinhada aos serviços irmãos do Mekano:

```text
billing-rest (aplicação Quarkus, recursos e DTOs)
  ├── billing-application (casos de uso e orquestração)
  ├── billing-infrastructure (JPA, Flyway, repositórios e adaptadores)
  └── billing-domain (modelo, regras, value objects, portas e eventos)

billing-application ──> billing-domain
billing-infrastructure ──> billing-domain
billing-rest ──> módulos de aplicação/infraestrutura
```

O domínio não deve importar Quarkus, JPA ou REST. Casos de uso dependem de portas; adaptadores concretos implementam essas portas nas camadas externas. Recursos REST não são donos de transações. A política detalhada será fechada na etapa `feature/billing-foundation`.

## Ownership e persistência

- Banco PostgreSQL próprio do Billing; nenhuma tabela compartilhada.
- Migrations Flyway começam em `V1` no histórico deste repositório.
- Não criar FKs entre serviços. Referenciar OS/cliente por identificadores externos quando o contrato de negócio exigir.
- Orçamentos, itens, pagamentos e outbox são as entidades iniciais candidatas; ver [modelo de dados](03-modelo-de-dados.md).

## Stack de referência

Java 17, Quarkus 3.36.0, Maven multi-módulo, PostgreSQL 16, Flyway, Hibernate ORM/Panache e MapStruct/Lombok são referências dos repositórios irmãos. Nenhuma dependência ou versão foi ainda configurada aqui.

## Comunicação externa

A Evolution API será avaliada como adaptador de saída de WhatsApp somente em `feature/billing-evolution-whatsapp`. O core não deve depender diretamente de Evolution. Não há neste plano implementação de webhook de resposta.

## Observabilidade, segurança e transações

Detalhes serão definidos ao implementar a fundação. Devem ser validados, no mínimo, limites transacionais no use case, logging sem credenciais/PII, configurações por ambiente e comportamento resiliente para integrações. Não inferir que esses controles já existem neste repositório.
