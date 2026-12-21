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

`OrcamentoService` e `PagamentoService` são beans CDI com constructor injection. Escritas são transacionais na camada de aplicação. Os adapters concretos implementam `OrcamentoRepositoryPort`, `PagamentoRepositoryPort` e `OutboxEventPort`; mappers convertem o domínio para JPA sem adicionar anotações de persistência ao domínio.

## Persistência e ownership

- Banco PostgreSQL 16 exclusivo; Hibernate ORM/Panache e Flyway (`migrate-at-start=true`, schema gerenciado apenas pelas migrations).
- Histórico local começa em V1 e termina atualmente em V10.
- A FK de itens aponta para orçamento; a FK de pagamento aponta para orçamento dentro do Billing. `ordem_servico_uuid` e referências do gateway não têm FK cross-service.
- Confirmação manual salva estado do pagamento e evento `PagamentoConfirmadoEvent` como JSONB persistente `PENDING` na mesma transação. A referência externa é registrada pelo operador; o Billing não consulta nem verifica um gateway. O relay do outbox publica os eventos em `os-inbound.fifo`.
- `iniciar` bloqueia pessimisticamente a linha do orçamento; `confirmar` bloqueia a linha do pagamento. Os locks de banco vivem nos adapters JPA e são mantidos pela transação do caso de uso para serializar retries concorrentes.
- O Billing não cria tabela de OS nem atualiza status da OS.

## API e estado de autenticação

O prefixo é `/api/v4`; contratos HTTP estão em [`README.md`](../README.md). Os endpoints exigem JWT EdDSA válido (`iss`/`aud` `mekano-api`) e o perfil da rota (`specs/SECURITY.md` §2); só o webhook do Mercado Pago é público, protegido pela assinatura `x-signature`. Erros seguem `application/problem+json`: entrada inválida `400`, não autenticado `401`, perfil insuficiente `403`, inexistente `404` e conflito de estado `409` (o Billing não devolve `422`, ADR-004).

Perfis por rota (claim `groups`; o administrador herda recepcionista e mecânico, e o cliente só acessa os próprios registros):

| Rotas | Perfis |
|---|---|
| Criar orçamento | recepcionista, serviço (`service:*`) |
| Consultar orçamento | recepcionista, mecânico, cliente |
| Aprovar e reprovar orçamento | cliente |
| Emitir adendo | mecânico |
| Iniciar e confirmar pagamento; sincronizar e cancelar pedido | recepcionista |
| Consultar pagamento; criar, consultar, repetir pedido e QR | recepcionista, cliente |
| Simular pagamento, POS, lojas e configuração | administrador |

## Stack e runtime

Java 17, Quarkus 3.36.0, Hibernate ORM/Panache, Flyway, PostgreSQL 16, REST Jackson, Bean Validation e SmallRye OpenAPI/Health. `Dockerfile` empacota fast-jar; `docker-compose.yml` inclui somente `billing-api` e `billing-db`, em rede/volume próprios. Detalhes em [operação local](06-operacao-local.md).

## Limites e próximos passos

A onda 5 acrescentou a consulta à OS, o outbox com relay para `os-inbound.fifo`, o consumo de `billing-os-events.fifo`, os avisos por WhatsApp (Evolution) e o gate de cobertura de 80%. Sonar segue pendente.
