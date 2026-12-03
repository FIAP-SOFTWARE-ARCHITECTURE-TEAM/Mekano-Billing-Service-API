# Testes e qualidade — estratégia planejada

> Há um workflow de build que executa `./mvnw -B -ntp verify`. Ainda não há testes de comportamento do Billing, relatórios de cobertura ou gates adicionais. Esta estratégia será ampliada nas etapas do [plano](02-plano-de-tarefas.md).

## Pirâmide prevista

- **Domínio:** JUnit 5, regras/invariantes, transições e value objects sem Quarkus.
- **Application:** Mockito para portas, casos de uso, erros e idempotência de operações.
- **Infrastructure:** testes de repositórios/migrations com PostgreSQL compatível e validação de persistência/outbox.
- **REST:** RestAssured para contratos, validação, códigos de erro e autorização quando definida.
- **Aceitação:** cenários BDD/Postman após o core e o runtime local existirem; registrar pré-requisitos e resultado reproduzível.
- **Evolution (fase final):** teste de contrato do adaptador HTTP sem credenciais reais nem dependência de WhatsApp real na suíte normal.

## Gates planejados

A branch `feature/billing-quality-gates` deve ampliar o CI atual para executar a suíte de testes, gerar relatório de cobertura e aplicar mínimo de 80%. Os testes BDD/Postman do fluxo de core devem estar prontos e verdes antes de começar `feature/billing-evolution-whatsapp`.

Cobertura deve ser medida sobre o código de produção relevante, com exclusões justificadas e explícitas; percentual sem relatório não satisfaz o aceite. O workflow atual verifica somente o build — ver [estado do workflow](../.github/workflows/README.md).

## Princípios de validação

- Testar regras e fluxos que representem comportamento, não getters triviais.
- Testar migrations desde banco vazio e transições de estado inválidas/duplicadas.
- Não depender de credenciais, endpoints externos ou telefone real em testes automatizados.
- Não declarar gates aprovados até haver execução registrada no CI implementado.
