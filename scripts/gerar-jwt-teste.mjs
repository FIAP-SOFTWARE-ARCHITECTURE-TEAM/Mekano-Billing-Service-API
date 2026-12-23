// Gera um par de chaves Ed25519 efêmero e um JWT EdDSA de teste (iss/aud mekano-api, 15 min), para rodar o
// Billing localmente ou no CI com autenticação ligada (RN-046). Nada é gravado em disco nem versionado.
//
// Uso:  node scripts/gerar-jwt-teste.mjs [perfil1,perfil2,...] [sub]
// Saída (linhas CHAVE=VALOR, aptas para $GITHUB_ENV ou "export"):
//   JWT_PUBLIC_KEY=<Base64 do DER SPKI>   -> variável do serviço (docker compose)
//   JWT_TESTE=<jwt>                       -> --env-var token=... do Newman / cabeçalho Authorization
import { generateKeyPairSync, randomUUID, sign } from 'node:crypto';

const perfis = (process.argv[2] ?? 'administrador,cliente').split(',').map((p) => p.trim()).filter(Boolean);
const sub = process.argv[3] ?? randomUUID();
const { publicKey, privateKey } = generateKeyPairSync('ed25519');
const agora = Math.floor(Date.now() / 1000);
const b64url = (valor) => Buffer.from(valor).toString('base64url');
const cabecalho = b64url(JSON.stringify({ alg: 'EdDSA', typ: 'JWT', kid: 'mekano-ed25519-01' }));
const payload = b64url(JSON.stringify({
  iss: 'mekano-api', aud: 'mekano-api', sub, name: 'Teste', groups: perfis,
  jti: randomUUID(), iat: agora, nbf: agora, exp: agora + 900,
}));
const assinatura = sign(null, Buffer.from(`${cabecalho}.${payload}`), privateKey).toString('base64url');

console.log(`JWT_PUBLIC_KEY=${publicKey.export({ type: 'spki', format: 'der' }).toString('base64')}`);
console.log(`JWT_TESTE=${cabecalho}.${payload}.${assinatura}`);
