# Guia de referência — saída WhatsApp via Evolution API

> **Status no Billing:** não integrado. Este documento prepara a etapa final `feature/billing-evolution-whatsapp`; não instala nem configura a Evolution e não representa uma funcionalidade já disponível.

## Fluxo observado no Mekano monolítico

No monólito, o evento `DiagnosticoFinalizadoEvent` é observado por `WhatsAppOrcamentoObserver` com fase `AFTER_SUCCESS`: a notificação só ocorre após o commit. O observer resolve OS, cliente/telefone, orçamento e veículo e chama a porta de notificação. `EvolutionApiNotifier` prepara a mensagem e usa `EvolutionApiRestClient`; falhas de envio são tratadas como falha do efeito colateral, sem desfazer a transação já confirmada.

Fontes confirmadas no repositório `Mekano-API`:

- `docs/EVOLUTION-WHATSAPP-SETUP.md` — setup e conexão da instância;
- `mekano-infrastructure/src/main/java/com/fiap/mekano/infrastructure/observer/WhatsAppOrcamentoObserver.java`;
- `mekano-infrastructure/src/main/java/com/fiap/mekano/infrastructure/whatsapp/EvolutionApiNotifier.java`;
- `mekano-infrastructure/src/main/java/com/fiap/mekano/infrastructure/whatsapp/EvolutionApiRestClient.java`;
- `mekano-infrastructure/src/main/java/com/fiap/mekano/infrastructure/whatsapp/dto/SendTextRequest.java`;
- `mekano-rest/src/main/resources/api-config.yml`, `docker-compose.yml` e `mekano-rest/src/main/java/com/fiap/mekano/rest/api/WebhookEvolutionResource.java` (webhook existente no monólito, fora do escopo atual do Billing).

Os caminhos acima são fontes do monólito, não arquivos deste repositório. Consulte a versão corrente desses arquivos antes de executar qualquer procedimento operacional.

## Endpoint e semântica da mensagem

O REST client confirmado faz `POST /message/sendText/{instanceName}` e envia a chave `apikey` no header. O corpo usa `number` (destinatário), `text` (mensagem) e `link_preview` opcional (o DTO do monólito assume `false` quando omitido). Exemplo estrutural sem credenciais:

```json
{
  "number": "<numero-destinatario-em-E.164>",
  "text": "<texto-da-mensagem>",
  "link_preview": false
}
```

O número pareado na instância é o **remetente** da mensagem. O campo `number` é o **destinatário**; não confundir os dois. Use formato E.164 conforme a documentação corrente da Evolution e valide cuidadosamente o destinatário antes de enviar.

A chamada manual, quando houver uma instância local conectada, segue o formato abaixo; não substitua os placeholders por credenciais versionadas:

```bash
curl -X POST "${EVOLUTION_API_URL}/message/sendText/${EVOLUTION_INSTANCE_NAME}" \
  -H "apikey: ${EVOLUTION_API_KEY}" \
  -H "Content-Type: application/json" \
  -d '{"number":"<destinatario-E.164>","text":"Teste manual","link_preview":false}'
```

No Compose do monólito, a URL interna observada é `http://evolution-api:5033`; para teste no host local, a porta publicada é `http://localhost:5033`. O nome `evolution-api` só resolve dentro da rede Docker correspondente.

## Variáveis e credenciais

| Variável | Uso observado |
|---|---|
| `EVOLUTION_API_URL` | URL base usada pelo Mekano para chamar a API Evolution. |
| `EVOLUTION_API_KEY` | Chave enviada pelo cliente Mekano no header `apikey`. |
| `EVOLUTION_INSTANCE_NAME` | Nome da instância usado na rota `sendText`. |
| `AUTHENTICATION_API_KEY` | Configuração da chave global na Evolution; precisa corresponder à chave usada pelo cliente. |
| `EVOLUTION_SERVER_URL` | URL externa/administrativa indicada pelo setup guide do monólito para operações de conexão; não é a mesma coisa que a URL base do client do Billing. |

Nunca versionar `.env`, chaves, tokens, QR, pairing codes ou respostas que contenham credenciais. A documentação do monólito também configura `EVOLUTION_WEBHOOK_TOKEN` para o webhook dele; o webhook de resposta está fora do escopo atual do Billing. Não copiar `EVOLUTION_INSTANCE_TOKEN` para o Billing sem comprovar uso em um contrato/fluxo necessário.

## Criar e parear uma instância

O procedimento operacional completo e atualizado está em `docs/EVOLUTION-WHATSAPP-SETUP.md` no Mekano-API. Os exemplos abaixo resumem os caminhos confirmados nesse guia; execute apenas em uma Evolution autorizada e mantenha chaves fora do histórico Git.

Defina `EVOLUTION_SERVER_URL` para a URL de administração/conexão do ambiente (no Compose do monólito, o host local confirmado é `http://localhost:5033`). Use as variáveis secretas já provisionadas, sem gravar seus valores em arquivos versionados. `EVOLUTION_SERVER_URL` é para este procedimento; o client de envio usa `EVOLUTION_API_URL`.

Criar uma instância com `qrcode: false` permite solicitar pairing code conforme o guia:

```bash
curl -s -X POST "${EVOLUTION_SERVER_URL}/instance/create" \
  -H "apikey: ${EVOLUTION_API_KEY}" \
  -H "Content-Type: application/json" \
  -d "{\"instanceName\":\"${EVOLUTION_INSTANCE_NAME}\",\"integration\":\"WHATSAPP-BAILEYS\",\"qrcode\":false}"
```

A resposta documentada indica instância inicialmente em `close`. Para solicitar pairing code, use o número que ficará pareado como remetente, em E.164; confirme o código no WhatsApp imediatamente (validade aproximada de 40 segundos segundo o setup guide):

```bash
curl -s "${EVOLUTION_SERVER_URL}/instance/connect/${EVOLUTION_INSTANCE_NAME}?number=${SENDER_NUMBER_E164}" \
  -H "apikey: ${EVOLUTION_API_KEY}"
```

Se optar por QR, o guia confirma a rota de connect sem `number`; obtenha o QR retornado e escaneie-o em **Aparelhos conectados** no WhatsApp:

```bash
curl -s "${EVOLUTION_SERVER_URL}/instance/connect/${EVOLUTION_INSTANCE_NAME}" \
  -H "apikey: ${EVOLUTION_API_KEY}"
```

QR e pairing code são credenciais temporárias: não os publique nem os versione. Verifique a conexão antes do envio manual:

```bash
curl -s "${EVOLUTION_SERVER_URL}/instance/connectionState/${EVOLUTION_INSTANCE_NAME}" \
  -H "apikey: ${EVOLUTION_API_KEY}"
```

O estado conectado esperado no guia é `open`. Em seguida, use o teste de `sendText` na seção anterior para um destinatário controlado e autorizado. O número pareado é remetente; `number` no payload de envio é destinatário.

Não há instância, credencial ou operação de pareamento configurada pelo Billing nesta branch. Não configurar webhook para o Billing: recebimento de resposta e processamento de SIM/NÃO permanecem fora deste escopo.
## Composição local e persistência

No `docker-compose.yml` do monólito, a Evolution API usa a imagem `evoapicloud/evolution-api:latest`, publica a porta `5033` e persiste dados por PostgreSQL configurado com `DATABASE_PROVIDER=postgresql` e banco `evolution` (com schema `public`). A instância/sessão também exige persistência conforme setup guide. Isso descreve o monólito, não um Compose existente do Billing.

Há discrepância a resolver antes de qualquer implantação: Docker Compose aponta para `latest`, enquanto o manifesto Kubernetes `k8s/evolution.yaml` fixa `evoapicloud/evolution-api:v2.3.7`. Não assumir equivalência; escolher e validar uma versão suportada e alinhar ambientes antes do uso.

## Sequenciamento no Billing

Evolution entra somente em `feature/billing-evolution-whatsapp`, após implementação do Billing core, testes BDD/Postman e gates de qualidade com cobertura mínima de 80%. O webhook de respostas fica fora do escopo desta integração. Ver [plano de execução](02-plano-de-tarefas.md) e [testes e qualidade](04-testes-e-qualidade.md).

