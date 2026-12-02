import { createRemoteJWKSet, jwtVerify } from 'jose';

export function tokenVerifier({ issuer, audience, keys }) {
  return async function verify(token) {
    const { payload } = await jwtVerify(token, keys, {
      issuer,
      audience,
      algorithms: ['RS256'],
      requiredClaims: ['exp', 'sub', 'iat'],
      maxTokenAge: '15m',
    });
    if (typeof payload.sub !== 'string' || !payload.sub || payload.sub.length > 128) return null;
    if (typeof payload.scope !== 'string' || !payload.scope.split(' ').includes('vani.tools')) return null;
    return payload.sub;
  };
}

export function authFromEnvironment(env) {
  const { VANI_OIDC_ISSUER: issuer, VANI_OIDC_AUDIENCE: audience, VANI_JWKS_URL: jwks } = env;
  if (!issuer || !audience || !jwks) throw new Error('Configure VANI_OIDC_ISSUER, VANI_OIDC_AUDIENCE and VANI_JWKS_URL.');
  const url = new URL(jwks);
  if (url.protocol !== 'https:' || url.username || url.password) throw new Error('JWKS requires an HTTPS URL.');
  return tokenVerifier({ issuer, audience, keys: createRemoteJWKSet(url, { timeoutDuration: 3_000 }) });
}
