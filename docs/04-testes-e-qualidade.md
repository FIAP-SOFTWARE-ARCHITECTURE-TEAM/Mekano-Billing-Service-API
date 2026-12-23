# Testes e qualidade

## Cobertura implementada

- **Domínio:** JUnit 5 puro cobre invariantes, regras, estados e value objects.
- **Application:** Mockito testa ports, fluxos, erros e idempotência.
- **Infrastructure:** `@QuarkusTest` valida Flyway V1–V10 desde banco vazio, mapeamento JPA, consultas, constraints/UUID, pagamento manual e pedido Mercado Pago/outbox usando PostgreSQL 16 DevServices.
- **REST:** RestAssured cobre criação/consulta/aprovação, validação de limites financeiros e body nulo/ausente, Problem Details, 400/404/409, replay, fluxo completo de pagamento sem credenciais, confirmação manual e persistência de evento outbox. Também cobre criação de pedido QR (por orçamento, por OS ou ambos), PNG, simulação, webhook idempotente, configuração e consultas somente leitura de POS/loja com gateway de teste. Os endpoints exigem JWT e o perfil da rota (só o webhook do Mercado Pago é público, com assinatura `x-signature`); entrada inválida responde `400` e conflito de estado `409`.
- **Atomicidade:** teste de integração força rollback da confirmação e verifica que pagamento e outbox não foram gravados.
- **Concorrência:** teste REST/integration dispara inícios e confirmações concorrentes contra PostgreSQL e verifica um pagamento por orçamento e um único evento de confirmação.

Execute `.\mvnw.cmd -B -ntp verify` (Windows) ou `./mvnw -B -ntp verify` (Linux/macOS). Os testes de integração precisam de Docker disponível para Quarkus DevServices/PostgreSQL 16.

## T7 — aceitação documentada

Os cenários BDD executáveis (Cucumber, RN-054) estão em `billing-rest/src/test/resources/features` (ver README); os roteiros manuais em Gherkin, em [`07-aceitacao-bdd.md`](07-aceitacao-bdd.md) e a coleção Postman executável em [`postman/mekano-billing-service.postman_collection.json`](postman/mekano-billing-service.postman_collection.json). A coleção cobre orçamento (criação, consulta, aprovação, reprovação), pagamento (início, consulta, confirmação idempotente) e erros RFC 7807 (`400`/`404`/`409`). Pode ser executada no Postman ou via Newman; a coleção não é executada no build.

## Pendências

Sonar permanece pendente. O adaptador Evolution tem testes em `AdaptersExternosTest`, sempre com cliente simulado (nenhuma chamada real).

## Gate de cobertura (80%)

O módulo `billing-coverage` mescla os `jacoco.exec` dos quatro módulos, gera o relatório agregado em `billing-coverage/target/site/jacoco/` e falha o `verify` quando a cobertura agregada de instruções ou de linhas fica abaixo de 80% (execução `jacoco-gate-80`). O CI roda o mesmo `./mvnw -B -ntp verify`. Evidência da última execução: ver a seção "Verificar o build" do README.

## Princípios

- Não usar credenciais ou endpoints externos reais na suíte.
- Não registrar sucesso falso em caso de falha inesperada; somente exceções de domínio e validação têm resposta RFC 7807 própria.
- Não marcar gates como aprovados sem execução registrada.
