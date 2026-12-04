# Operação local — Mekano Billing

## Pré-requisitos e configuração

Requer Java 17 para Maven e Docker Desktop/Engine para Compose e testes DevServices. O arquivo `.env` é opcional e serve para customizar banco e portas. Os valores padrão locais são usuário/senha `mekano`/`mekano`, API 8083 e PostgreSQL 5435.

## Subir e verificar

```powershell
docker compose up -d --build
docker compose ps
curl.exe -fsS http://localhost:8083/q/health/ready
```

O Compose inicia somente `billing-api` e `billing-db`, em rede privada e volume `billing_db_data` próprios. A API aguarda o healthcheck do PostgreSQL; Flyway aplica V1–V4 no startup. Rotas de negócio ficam sob `http://localhost:8083/api/v4`; OpenAPI/Swagger em `/q/openapi` e `/q/swagger-ui`.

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
