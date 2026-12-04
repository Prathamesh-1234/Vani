import assert from 'node:assert/strict';
import test from 'node:test';
import { once } from 'node:events';
import { createLocalJWKSet, exportJWK, generateKeyPair, SignJWT } from 'jose';
import { tokenVerifier } from '../src/auth.js';
import { createGateway } from '../src/gateway.js';
import { createProviders } from '../src/providers.js';

async function running(t, overrides = {}) {
  const server = createGateway({ verify: async (token) => token === 'good' ? 'user1' : null, providers: {}, ...overrides });
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => new Promise((resolve, reject) => server.close((error) => error ? reject(error) : resolve())));
  return (path, payload, headers = {}) => fetch('http://127.0.0.1:' + server.address().port + path, {
    method: 'POST',
    body: JSON.stringify(payload),
    headers: { 'Content-Type': 'application/json', Authorization: 'Bearer good', ...headers },
  });
}

test('requires authentication and explicit online consent before calling a provider', async (t) => {
  let called = 0;
  const post = await running(t, { providers: { search: async (input) => ({ called: ++called, input }) } });
  const body = { query: 'next train', consent: true };
  assert.equal((await post('/v1/search', body, { Authorization: 'Bearer bad' })).status, 401);
  assert.equal((await post('/v1/search', { ...body, consent: false })).status, 400);
  assert.equal((await post('/v1/search', { ...body, query: 'Line\nBreak' })).status, 400);
  assert.equal((await post('/v1/search', { ...body, query: 'x'.repeat(5000) })).status, 413);
  assert.equal(called, 0);
  const response = await post('/v1/search', { ...body, unrelated: 'private note' });
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('cache-control'), 'no-store');
  assert.deepEqual(await response.json(), { called: 1, input: { query: 'next train' } });
});

test('reports disabled providers and does not leak upstream errors', async (t) => {
  const post = await running(t, {
    providers: {
      search: async () => { throw new Error('credentials, raw JSON and internal URL'); },
      places: async () => { throw new DOMException('internal address', 'TimeoutError'); },
    },
  });
  const search = await post('/v1/search', { query: 'parks', consent: true });
  assert.equal(search.status, 502);
  assert.deepEqual(await search.json(), { error: 'provider_unavailable' });
  const places = await post('/v1/places', { query: 'parks', consent: true });
  assert.equal(places.status, 504);
  assert.deepEqual(await places.json(), { error: 'provider_timeout' });
  assert.equal((await post('/v1/routes', { consent: true })).status, 503);
});

test('enforces per-subject limits and resets the rate window', async (t) => {
  let time = 0;
  const post = await running(t, {
    verify: async (token) => token,
    providers: { search: async () => ({ results: [] }) },
    requestsPerMinute: 1,
    clock: () => time,
  });
  const body = { query: 'library', consent: true };
  assert.equal((await post('/v1/search', body)).status, 200);
  assert.equal((await post('/v1/search', body)).status, 429);
  assert.equal((await post('/v1/search', body, { Authorization: 'Bearer another' })).status, 200);
  time += 60_000;
  assert.equal((await post('/v1/search', body)).status, 200);
});

test('providers use fixed HTTPS hosts, minimal field masks and source links', async () => {
  const calls = [];
  const providers = createProviders({
    searchKey: 'fake-search',
    mapsKey: 'fake-maps',
    now: () => new Date('2026-12-03T10:00:00Z'),
    fetcher: async (url, options) => {
      calls.push([new URL(url), options]);
      if (calls.length === 1) return Response.json({ web: { results: [
        { title: 'Library', description: 'Open during daylight', url: 'https://example.com/library' },
        { title: 'Unsafe URL', url: 'javascript:alert(1)' },
      ] } });
      if (calls.length === 2) return Response.json({ places: [
        { displayName: { text: 'Library' }, formattedAddress: 'Main Street', googleMapsUri: 'https://maps.google.com/example' },
      ] });
      return Response.json({ routes: [{ distanceMeters: 1234, duration: '180s' }] });
    },
  });
  assert.equal((await providers.search({ query: 'library & park' })).results.length, 1);
  assert.equal((await providers.places({ query: 'library' })).results[0].address, 'Main Street');
  assert.equal((await providers.routes({ origin: 'Home', destination: 'Library' })).results[0].duration, '180s');
  assert.deepEqual(calls.map(([url]) => url.hostname), ['api.search.brave.com', 'places.googleapis.com', 'routes.googleapis.com']);
  assert.equal(calls[0][0].searchParams.get('q'), 'library & park');
  assert.equal(calls[1][1].headers['X-Goog-FieldMask'], 'places.displayName,places.formattedAddress,places.googleMapsUri');
  assert.ok(calls.every(([, options]) => options.signal && options.redirect === 'error'));
});

test('discards oversized provider responses before parsing them', async () => {
  const providers = createProviders({
    searchKey: 'fixture',
    fetcher: async () => Response.json({ web: { results: [] }, padding: 'x'.repeat(513 * 1024) }),
  });
  await assert.rejects(providers.search({ query: 'fixture' }), /size limit/);
});

test('verifies real RSA signatures, requested scope, audience and expiry', async () => {
  const issuer = 'https://issuer.example';
  const { privateKey, publicKey } = await generateKeyPair('RS256');
  const verify = tokenVerifier({ issuer, audience: 'vani', keys: createLocalJWKSet({ keys: [await exportJWK(publicKey)] }) });
  const sign = (scope, audience, expires = '5m') => new SignJWT({ scope })
    .setProtectedHeader({ alg: 'RS256' }).setIssuer(issuer).setAudience(audience)
    .setSubject('test-user').setIssuedAt().setExpirationTime(expires).sign(privateKey);
  assert.equal(await verify(await sign('vani.tools', 'vani')), 'test-user');
  assert.equal(await verify(await sign('read', 'vani')), null);
  await assert.rejects(verify(await sign('vani.tools', 'wrong')));
  await assert.rejects(verify(await sign('vani.tools', 'vani', '1m ago')));
});
