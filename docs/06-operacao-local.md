# Operação local — Mekano Billing

## Pré-requisitos e configuração

Requer Java 17 para Maven e Docker Desktop/Engine para Compose e testes DevServices. O arquivo `.env` é opcional e serve para customizar banco e portas. Os valores padrão locais são usuário/senha `mekano`/`mekano`, API 8083 e PostgreSQL 5435.

## Subir e verificar

```powershell
docker compose up -d --build
docker compose ps
curl.exe -fsS http://localhost:8083/q/health/ready
```

O Compose inicia somente `billing-api` e `billing-db`, em rede privada e volume `billing_db_data` próprios. A API aguarda o healthcheck do PostgreSQL; Flyway aplica V1–V5 no startup. Rotas de negócio ficam sob `http://localhost:8083/api/v4`; OpenAPI/Swagger em `/q/openapi` e `/q/swagger-ui`.

## Mercado Pago local

Nos perfis `dev`/`test` o gateway padrão é `fake`: não há chamadas externas e `simular-pagamento`
fica habilitado. O Compose roda com `QUARKUS_PROFILE=prod` e, sem `.env`, usa `mercado-pago` com
simulação desabilitada. Para simular localmente no Compose sem credenciais, crie o `.env` a partir
de `.env.example` (que já define `MERCADO_PAGO_GATEWAY=fake`).

Para usar a Orders API real no Compose, preencha no `.env`:

```env
MERCADO_PAGO_GATEWAY=mercado-pago
MERCADO_PAGO_ACCESS_TOKEN=...
MERCADO_PAGO_EXTERNAL_POS_ID=...
MERCADO_PAGO_NOTIFICATION_URL=https://<subdominio>.ngrok-free.app/api/v4/mercado-pago/webhooks
MERCADO_PAGO_WEBHOOK_SECRET=...
MERCADO_PAGO_PERMITIR_SIMULACAO=false
```

O webhook exige URL pública. Em desenvolvimento, suba `ngrok http 8083`, cadastre a URL gerada no
painel da aplicação no Mercado Pago e replique-a em `MERCADO_PAGO_NOTIFICATION_URL` (usada apenas
para conferência em `/configuracao`; a Orders API não recebe a URL no corpo da order). O token nunca
deve ser commitado; `.env` é ignorado pelo git. Consulte
[`08-integracao-mercado-pago.md`](08-integracao-mercado-pago.md).

Para build/teste sem Compose, execute `.\mvnw.cmd -B -ntp verify` no Windows ou `./mvnw -B -ntp verify` em Linux/macOS. Os testes de integração iniciam PostgreSQL 16 via DevServices e requerem Docker.

## Acesso à API neste estágio

Todos os endpoints estão públicos neste estágio: não há serviço de identidade nem enforcement de autenticação/autorização. Como referência legada, GET de orçamento usava `admin`, `atendente`, `mecanico` e `cliente`; aprovar/reprovar eram públicos por UUID; criação de orçamento no Billing não tinha equivalente. A confirmação de pagamento usava `admin`/`financeiro` (`OrdemDeServicoResource.confirmarPagamento`; AGENTS.md registra a mesma política para `PagamentoResource`). Essas políticas são apenas contexto histórico e não são aplicadas pelo runtime.

## Reset local

> **Destrutivo:** execute apenas no projeto local próprio do Billing. Isso remove permanentemente todos os dados do volume `billing_db_data` deste Compose.

```powershell
docker compose down -v
docker compose up -d --build
```

O comando para subir novamente não requer `.env` nem chave de autenticação. Não executar contra containers, volumes ou serviços compartilhados/externos.
