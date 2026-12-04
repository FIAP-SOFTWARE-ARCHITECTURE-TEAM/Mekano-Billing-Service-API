# Operação local — Mekano Billing

## Pré-requisitos e configuração

Requer Java 17 para Maven e Docker Desktop/Engine para Compose e testes DevServices. Antes de iniciar o Compose, copie `.env.example` para `.env` e forneça a chave pública confiável do emissor JWT no caminho definido por `BILLING_JWT_PUBLIC_KEY_FILE` (padrão `./secrets/billing-public-key.pem`). Esse arquivo precisa existir no host: sem `.env` e sem a chave, o Compose não inicia a API. O usuário e a senha do banco têm default `mekano`/`mekano` para desenvolvimento local e podem ser sobrescritos no `.env`; as portas locais também podem ser ajustadas ali (API 8083, PostgreSQL 5435).

## Subir e verificar

```powershell
docker compose up -d --build
docker compose ps
curl.exe -fsS http://localhost:8083/q/health/ready
```

O Compose inicia somente `billing-api` e `billing-db`, em rede privada e volume `billing_db_data` próprios. A API aguarda o healthcheck do PostgreSQL; Flyway aplica V1–V4 no startup. Rotas de negócio ficam sob `http://localhost:8083/api/v4`; OpenAPI/Swagger em `/q/openapi` e `/q/swagger-ui`.

Para build/teste sem Compose, execute `.\mvnw.cmd -B -ntp verify` no Windows ou `./mvnw -B -ntp verify` em Linux/macOS. Os testes de integração iniciam PostgreSQL 16 via DevServices e requerem Docker.

## JWT para operações de pagamento

Todos os recursos de `/api/v4/pagamentos` exigem autenticação. A chave pública confiável é requisito para subir a API e validar os JWTs aceitos. Obtenha-a do emissor confiável e salve-a em `./secrets/billing-public-key.pem` (caminho padrão), ou configure outro caminho host em `BILLING_JWT_PUBLIC_KEY_FILE` no `.env`. O Compose monta esse arquivo como somente leitura em `/run/secrets/billing-public-key.pem` e configura o Quarkus para validar a assinatura usando esse caminho. O diretório `secrets/` já é ignorado pelo Git: não versione nem compartilhe a chave, tokens ou credenciais. O token precisa ser emitido pelo emissor confiável e conter uma das roles esperadas (`admin` ou `financeiro`); o Billing não cria identidade nem token de teste. A configuração local aceita arquivo, não URL. Aprovação/reprovação de orçamento permanece pública por UUID conforme decisão legada D20.

## Reset local

> **Destrutivo:** execute apenas no projeto local próprio do Billing. Isso remove permanentemente todos os dados do volume `billing_db_data` deste Compose.

```powershell
docker compose down -v
docker compose up -d --build
```

O comando para subir novamente pressupõe que `.env` e o arquivo da chave pública confiável já estejam configurados conforme as instruções acima. Não executar contra containers, volumes ou serviços compartilhados/externos.
