# Escopo — Mekano Billing Service API

## Missão planejada

O Billing será responsável pelos orçamentos vinculados ao fluxo comercial da oficina e pelos pagamentos associados a esses orçamentos: criação e consulta do orçamento, itens/valores, decisão do cliente e acompanhamento de pagamento, conforme contratos a definir nas etapas de domínio e API.

## Limites de ownership

**Dentro do Billing (planejado):** orçamento, seus itens/snapshot de valores, registros de pagamento e eventos de integração que o próprio serviço precise publicar/processar com confiabilidade (outbox).

**Fora do Billing:** ordem de serviço, clientes, veículos, catálogo de peças/serviços, saldo e movimentos de estoque, requisição/NF de entrada, entrega do veículo, autenticação central e recebimento de respostas WhatsApp por webhook nesta fase. Identificadores de recursos externos serão referências, não chaves estrangeiras para bancos de outros serviços.

O envio de WhatsApp via Evolution é explicitamente posterior ao core, aos testes BDD/Postman e aos quality gates; não está implementado.

## Estado verificado

O repositório contém a fundação Java/Maven/Quarkus com quatro módulos, domínio financeiro, casos de uso, persistência PostgreSQL/Flyway, outbox transacional, API REST `/api/v4`, runtime Docker Compose e — desde T7 — cenários BDD e coleção Postman. Integração Evolution continua fora do escopo desta etapa.

## Contexto e resetabilidade

A entrega é acadêmica e resetável, sem produção. O banco do Billing será isolado dos demais serviços. Após a criação futura de um Compose próprio, `docker compose down -v` remove volumes locais e é destrutivo; usá-lo somente para o ambiente local e volume próprio do Billing, nunca para dados compartilhados.

## Critérios de escopo

- O serviço não passa a ser proprietário de OS ou estoque.
- Dados de outros serviços são referenciados por UUID/identificador e integrados por contratos explícitos.
- A integração externa não pode ser apresentada como existente antes da etapa indicada no [plano](02-plano-de-tarefas.md).
- A implementação deve começar somente após aprovação do respectivo PR da etapa anterior.
