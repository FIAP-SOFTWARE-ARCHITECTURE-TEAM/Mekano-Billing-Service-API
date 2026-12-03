# Operação local — estado e plano

## Estado atual

O Billing possui Maven Wrapper e skeleton Java/Quarkus compilável. Para verificar a fundação, execute `.\mvnw.cmd -B -ntp verify` no Windows ou `./mvnw -B -ntp verify` em Linux/macOS, com Java 17. Não há banco, migrations, endpoints de negócio ou `docker-compose.yml`; portanto, a aplicação ainda não fornece um runtime local funcional, portas de negócio, credenciais ou conexão DBeaver. Não copiar comandos de execução do monólito/Supplies como se funcionassem aqui.

## Planejamento

O runtime local será criado na branch `feature/billing-local-runtime`, depois das etapas de fundação, domínio, casos de uso, persistência e API. A configuração deverá manter o banco do Billing isolado, documentar variáveis sem credenciais reais e permitir iniciar e testar o serviço de forma reproduzível. A integração Evolution terá instruções próprias em [guia Evolution](05-evolution-whatsapp.md) e será adicionada somente na etapa final.

## Reset local

O fluxo acadêmico é resetável e não há ambiente de produção neste projeto. Quando o Compose próprio existir, `docker compose down -v` poderá remover **permanentemente os volumes locais definidos por aquele Compose**, incluindo dados do banco. Usar somente no ambiente local e após conferir que o projeto/volume é o próprio Billing. Nunca aplicar a opção `-v` a dados compartilhados, ambiente externo ou serviço de outro repositório.
