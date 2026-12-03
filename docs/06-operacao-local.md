# Operação local — estado e plano

## Estado atual

Esta branch (`start`) é documental. Não existe `pom.xml`, wrapper Maven, código compilável, banco, migration, API ou `docker-compose.yml` do Billing; portanto, ainda não há comandos de inicialização, portas, credenciais locais ou conexão DBeaver a publicar. Não copiar comandos de execução do monólito/Supplies como se funcionassem aqui.

## Planejamento

O runtime local será criado na branch `feature/billing-local-runtime`, depois das etapas de fundação, domínio, casos de uso, persistência e API. A configuração deverá manter o banco do Billing isolado, documentar variáveis sem credenciais reais e permitir iniciar e testar o serviço de forma reproduzível. A integração Evolution terá instruções próprias em [guia Evolution](05-evolution-whatsapp.md) e será adicionada somente na etapa final.

## Reset local

O fluxo acadêmico é resetável e não há ambiente de produção neste projeto. Quando o Compose próprio existir, `docker compose down -v` poderá remover **permanentemente os volumes locais definidos por aquele Compose**, incluindo dados do banco. Usar somente no ambiente local e após conferir que o projeto/volume é o próprio Billing. Nunca aplicar a opção `-v` a dados compartilhados, ambiente externo ou serviço de outro repositório.
