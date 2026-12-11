# Testes e qualidade

## Cobertura implementada

- **Domínio:** JUnit 5 puro cobre invariantes, regras, estados e value objects.
- **Application:** Mockito testa ports, fluxos, erros e idempotência.
- **Infrastructure:** `@QuarkusTest` valida Flyway V1–V5 desde banco vazio, mapeamento JPA, consultas, constraints/UUID, pagamento manual e pedido Mercado Pago/outbox usando PostgreSQL 16 DevServices.
- **REST:** RestAssured cobre criação/consulta/aprovação, validação de limites financeiros e body nulo/ausente, Problem Details, 404/409/422, replay, fluxo completo de pagamento sem credenciais, confirmação manual e persistência de evento outbox. Também cobre criação de pedido QR (por orçamento, por OS ou ambos), PNG, simulação, webhook idempotente, configuração e consultas somente leitura de POS/loja com gateway de teste. Todos os endpoints estão públicos neste estágio; papéis legados documentados são apenas referência.
- **Atomicidade:** teste de integração força rollback da confirmação e verifica que pagamento e outbox não foram gravados.
- **Concorrência:** teste REST/integration dispara inícios e confirmações concorrentes contra PostgreSQL e verifica um pagamento por orçamento e um único evento de confirmação.

Execute `.\mvnw.cmd -B -ntp verify` (Windows) ou `./mvnw -B -ntp verify` (Linux/macOS). Os testes de integração precisam de Docker disponível para Quarkus DevServices/PostgreSQL 16.

## T7 — aceitação documentada

Os cenários BDD (Gherkin) estão em [`07-aceitacao-bdd.md`](07-aceitacao-bdd.md) e a coleção Postman executável em [`postman/mekano-billing-service.postman_collection.json`](postman/mekano-billing-service.postman_collection.json). A coleção cobre orçamento (criação, consulta, aprovação, reprovação), pagamento (início, consulta, confirmação idempotente) e erros RFC 7807 (`400`/`404`/`409`/`422`). Pode ser executada no Postman ou via Newman; a automação dentro do build pertence a T8.

## Ainda pendente (T8/T9)

O workflow CI atual não é declarado como gate de cobertura e nenhum mínimo de 80% está configurado. Sonar/relatório/gates devem ser entregues em T8. Testes do adaptador Evolution pertencem a T9, que permanece bloqueada até T8 e não tem implementação nesta branch.

## Princípios

- Não usar credenciais ou endpoints externos reais na suíte.
- Não registrar sucesso falso em caso de falha inesperada; somente exceções de domínio e validação têm resposta RFC 7807 própria.
- Não marcar gates como aprovados sem execução registrada.
