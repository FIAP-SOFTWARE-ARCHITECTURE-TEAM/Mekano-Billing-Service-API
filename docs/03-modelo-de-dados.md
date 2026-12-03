# Modelo de dados e migrations planejadas

> Não há schema ou migration no Billing nesta branch. Esta proposta orienta a etapa de persistência e deverá ser revisada antes de implementação.

## Histórico próprio

O Billing inicia um histórico Flyway independente em `V1`; não copia o histórico nem os números de migrations do monólito ou do Supplies. `V1` significa a primeira migration **deste serviço**, não uma continuação global do Mekano.

A Fase/API `/api/v4` do Supplies também não significa Flyway V4. No Supplies, `V4` do Flyway criou movimentos de estoque; esse schema não pertence ao Billing.

## Migrations iniciais propostas

| Sequência proposta | Responsabilidade |
|---|---|
| `V1__create_orcamentos.sql` | Aggregate/cabeçalho do orçamento, status, totais e referências externas necessárias. |
| `V2__create_itens_orcamento.sql` | Itens e snapshots de descrição/valor pertencentes ao orçamento. |
| `V3__create_pagamentos.sql` | Registros e estado de pagamentos associados ao orçamento, com referências externas sem FK cross-service. |
| `V4__create_outbox_events.sql` | Eventos a publicar de forma confiável; identidade/idempotência e estado de processamento a definir. |

Os nomes e a granularidade são propostas, não arquivos existentes. Os estados e as regras de transição/idempotência do domínio foram definidos em `feature/billing-domain`; restrições relacionais, índices, auditoria e exclusão lógica continuam para a etapa de persistência.

## Referências do monólito — não copiar migrations

Para orientar a migração de conceitos, o monólito contém:

- `V19__create_orcamentos_table.sql`: tabela de orçamento;
- `V27__add_payment_fields_to_ordens_de_servico.sql`: campos de pagamento adicionados à OS;
- `V30__create_processed_events_table.sql`: registro de eventos processados;
- `V38__fix_os_remove_dead_columns_add_data_fim_diagnostico.sql`: remove campos inconsistentes da OS.

Esses números e alterações pertencem ao monólito. Billing não deve continuar esse histórico nem repetir o acoplamento de pagamento à tabela de OS; os conceitos serão modelados no ownership próprio do Billing.

## O que não criar no Billing

Não criar tabela de OS, estoque, movimentos, peças, catálogo, requisição, NF de entrada ou entrega. Não usar FK para banco de outro serviço. Guardar somente identificadores externos estritamente necessários ao contexto do orçamento/pagamento.
