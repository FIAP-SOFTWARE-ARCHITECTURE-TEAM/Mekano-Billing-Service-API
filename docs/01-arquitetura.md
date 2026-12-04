# Arquitetura — Mekano Billing Service API

T4–T6 estão implementadas na branch integrada `feature/entities-resources-databases`. A arquitetura mantém quatro módulos e o domínio sem dependências de framework.

## Camadas e dependências

```text
billing-rest (Quarkus, REST/DTOs/validação)
  ├── billing-application (casos de uso CDI e transações)
  ├── billing-infrastructure (JPA, Flyway e adapters)
  └── billing-domain (modelo, regras, portas e eventos puros)

billing-application ──> billing-domain
billing-infrastructure ──> billing-domain
billing-rest ──> application + infrastructure
```

`OrcamentoService` e `PagamentoService` são beans CDI com constructor injection. Escritas são transacionais na camada de aplicação. Os adapters concretos implementam `OrcamentoRepositoryPort`, `PagamentoRepositoryPort` e `PagamentoConfirmadoOutboxPort`; mappers convertem o domínio para JPA sem adicionar anotações de persistência ao domínio.

## Persistência e ownership

- Banco PostgreSQL 16 exclusivo; Hibernate ORM/Panache e Flyway (`migrate-at-start=true`, schema gerenciado apenas pelas migrations).
- Histórico local começa em V1 e termina atualmente em V4: orçamentos, itens, pagamentos e outbox.
- A FK de itens aponta para orçamento; a FK de pagamento aponta para orçamento dentro do Billing. `ordem_servico_uuid` e referências do gateway não têm FK cross-service.
- Confirmação manual autorizada salva estado do pagamento e evento `PagamentoConfirmadoEvent` como JSONB persistente `PENDING` na mesma transação. A referência externa é registrada pelo operador; o Billing não consulta nem verifica um gateway. Não há publisher, broker ou webhook nesta etapa.
- `iniciar` bloqueia pessimisticamente a linha do orçamento; `confirmar` bloqueia a linha do pagamento. Os locks de banco vivem nos adapters JPA e são mantidos pela transação do caso de uso para serializar retries concorrentes.
- O Billing não cria tabela de OS nem atualiza status da OS.

## API e autenticação

O prefixo é `/api/v4`; contratos HTTP estão em [`README.md`](../README.md). Aprovar/reprovar orçamento continua público por UUID (D20). Iniciação, consulta e confirmação de pagamento exigem papel `admin` ou `financeiro` via `@RolesAllowed`; JWT é validado por SmallRye JWT quando uma chave pública confiável é configurada pelo ambiente.

Os repositórios irmãos não fornecem um contrato de emissor/chave ativo e o Billing não cria identidade de teste em runtime. Antes de habilitar chamadas reais de pagamento, o ambiente consumidor deve fornecer `mp.jwt.verify.publickey.location` (ou `MP_JWT_VERIFY_PUBLICKEY_LOCATION`) com a chave pública confiável. Sem ela, o acesso permanece fechado; testes usam apenas `@TestSecurity`.

## Stack e runtime

Java 17, Quarkus 3.36.0, Hibernate ORM/Panache, Flyway, PostgreSQL 16, REST Jackson, Bean Validation, SmallRye OpenAPI/Health e SmallRye JWT. `Dockerfile` empacota fast-jar; `docker-compose.yml` inclui somente `billing-api` e `billing-db`, em rede/volume próprios. Detalhes em [operação local](06-operacao-local.md).

## Limites e próximos passos

Sem consulta a OS/cliente/catálogo, emissão de WhatsApp, dependência da Evolution, webhook ou broker. T7 (BDD/Postman), T8 (quality/coverage gates) e T9 (Evolution) continuam pendentes.
