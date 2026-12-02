import { createServer } from 'node:http';

const operations = new Map([
  ['/v1/search', ['search', ['query']]],
  ['/v1/places', ['places', ['query']]],
  ['/v1/routes', ['routes', ['origin', 'destination']]],
]);

const limitBytes = 4096;
const quotaWindow = 60_000;

export function createGateway({ verify, providers, requestsPerMinute = 20, clock = Date.now }) {
  let window = -1;
  const quota = new Map();

  function take(subject) {
    const current = Math.floor(clock() / quotaWindow);
    if (current !== window) {
      window = current;
      quota.clear();
    }
    if (!quota.has(subject) && quota.size >= 10_000) return false;
    const used = quota.get(subject) ?? 0;
    if (used >= requestsPerMinute) return false;
    quota.set(subject, used + 1);
    return true;
  }

  return createServer({ requestTimeout: 10_000, headersTimeout: 5_000 }, async (request, response) => {
    const send = (status, body) => {
      response.writeHead(status, {
        'Content-Type': 'application/json',
        'Cache-Control': 'no-store',
        'X-Content-Type-Options': 'nosniff',
      });
      response.end(JSON.stringify(body));
    };
    if (request.method === 'GET' && request.url === '/healthz') return send(200, { ok: true });

    const operation = operations.get(request.url);
    if (request.method !== 'POST' || !operation) return send(404, { error: 'not_found' });
    const [key, fields] = operation;
    const auth = request.headers.authorization ?? '';
    if (!/^Bearer [A-Za-z0-9._~-]{1,4096}$/.test(auth)) return send(401, { error: 'unauthorized' });
    let subject;
    try { subject = await verify(auth.slice(7)); } catch { return send(401, { error: 'unauthorized' }); }
    if (!subject) return send(401, { error: 'unauthorized' });
    if (!providers[key]) return send(503, { error: 'provider_disabled' });
    if (request.headers['content-type']?.split(';')[0].trim() !== 'application/json') {
      return send(415, { error: 'json_required' });
    }
    if (Number(request.headers['content-length']) > limitBytes) return send(413, { error: 'body_too_large' });

    let payload;
    try {
      payload = await readJson(request);
    } catch (failure) {
      if (failure.code === 'BODY_LIMIT') return send(413, { error: 'body_too_large' });
      return send(400, { error: 'invalid_json' });
    }
    if (!payload || typeof payload !== 'object' || Array.isArray(payload) || payload.consent !== true) {
      return send(400, { error: 'online_consent_required' });
    }
    const argumentsByName = {};
    for (const field of fields) {
      if (typeof payload[field] !== 'string') return send(400, { error: 'invalid_arguments' });
      const value = payload[field].trim();
      if (!value || value.length > 240 || /[\u0000-\u001f\u007f]/u.test(value)) {
        return send(400, { error: 'invalid_arguments' });
      }
      argumentsByName[field] = value;
    }
    if (!take(subject)) return send(429, { error: 'rate_limited' });
    try {
      return send(200, await providers[key](argumentsByName));
    } catch (failure) {
      const timedOut = failure.name === 'TimeoutError';
      return send(timedOut ? 504 : 502, { error: timedOut ? 'provider_timeout' : 'provider_unavailable' });
    }
  });
}

async function readJson(request) {
  const chunks = [];
  let size = 0;
  for await (const chunk of request.iterator({ destroyOnReturn: false })) {
    size += chunk.length;
    if (size > limitBytes) {
      request.resume();
      throw Object.assign(new Error('Body limit exceeded.'), { code: 'BODY_LIMIT' });
    }
    chunks.push(chunk);
  }
  return JSON.parse(Buffer.concat(chunks).toString('utf8'));
}
