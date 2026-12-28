# Operação local — Mekano Billing

## Pré-requisitos e configuração

Requer Java 17 para Maven e Docker Desktop/Engine para Compose e testes DevServices. O arquivo `.env` é opcional e serve para customizar banco e portas. Os valores padrão locais são usuário/senha `mekano`/`mekano`, API 8083 e PostgreSQL 5435.

## Subir e verificar

```powershell
docker compose up -d --build
docker compose ps
curl.exe -fsS http://localhost:8083/q/health/ready
```

O Compose inicia somente `billing-api` e `billing-db`, em rede privada e volume `billing_db_data` próprios. A API aguarda o healthcheck do PostgreSQL; Flyway aplica V1–V10 no startup. Rotas de negócio ficam sob `http://localhost:8083/api/v4`; OpenAPI/Swagger em `/q/openapi` e `/q/swagger-ui`.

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

Os endpoints validam o JWT EdDSA (RN-046, `specs/SECURITY.md` §2): assinatura com a chave pública Ed25519 em `JWT_PUBLIC_KEY` (PEM ou Base64), `iss`/`aud` iguais a `mekano-api` (`JWT_ISSUER`/`JWT_AUDIENCE`), `exp` com tolerância `JWT_CLOCK_SKEW` e perfis por rota. O webhook do Mercado Pago é público e protegido pela assinatura `x-signature`. Localmente, `node scripts/gerar-jwt-teste.mjs` gera um par de teste.

## Variáveis de ambiente das integrações

Nenhum segredo vai para o repositório; em produção os segredos ficam no Secret do Kubernetes e o restante no ConfigMap (`k8s/base/configmap.yaml`). A lista completa, com valores locais, está em `.env.example`.

| Grupo | Variáveis |
|---|---|
| Mensageria | `BILLING_MESSAGING_PUBLISHER` (`log`/`sqs`), `BILLING_CONSUMER_ENABLED`, `OS_INBOUND_QUEUE_URL`, `BILLING_OS_EVENTS_QUEUE_URL`, `BILLING_OS_EVENTS_DLQ_URL`, `AWS_REGION` |
| Login de serviço (substitui o antigo `BILLING_SERVICE_TOKEN`) | `AUTH_API_URL`, `BILLING_SERVICE_ID`, `BILLING_SERVICE_SECRET`, `BILLING_SERVICE_TOKEN_MARGEM`; o Billing chama `POST /auth/token/servico` e guarda o token em cache até o `exp` |
| Serviços chamados | `REGISTRY_GATEWAY`, `REGISTRY_API_URL`, `OS_GATEWAY`, `OS_API_URL` (`fake` localmente, `rest` em produção) |
| JWT dos endpoints | `JWT_PUBLIC_KEY`, `JWT_ISSUER`, `JWT_AUDIENCE`, `JWT_CLOCK_SKEW` |
| WhatsApp (Evolution) | `EVOLUTION_GATEWAY`, `EVOLUTION_API_URL`, `EVOLUTION_API_KEY`, `EVOLUTION_INSTANCE`, `BILLING_NUMERO_RECEPCAO`, `BILLING_AVISO_INTERVALOS` |
| Mercado Pago | `MERCADO_PAGO_*`, incluindo `MERCADO_PAGO_WEBHOOK_TOLERANCIA` (janela do `ts` da assinatura, padrão 5m) |
| Jobs | `BILLING_JOB_EXPIRACAO_INTERVALO`, `BILLING_JOB_OUTBOX_INTERVALO`, `BILLING_JOB_AVISOS_INTERVALO` |

O relay do outbox publica por OS na ordem (`MessageGroupId = osUuid`): ao primeiro erro de uma OS, os eventos seguintes dela esperam o próximo ciclo; cada evento tem backoff exponencial (10 s até 10 min) e, após 10 tentativas, vira `FAILED` com alerta. Os timestamps dos eventos (`occurredAt`, `expiraEm`, `pagoEm`) saem em UTC truncados a segundos (`YYYY-MM-DDTHH:mm:ssZ`).

## Reset local

> **Destrutivo:** execute apenas no projeto local próprio do Billing. Isso remove permanentemente todos os dados do volume `billing_db_data` deste Compose.

```powershell
docker compose down -v
docker compose up -d --build
```

O comando para subir novamente não requer `.env` nem chave de autenticação. Não executar contra containers, volumes ou serviços compartilhados/externos.
