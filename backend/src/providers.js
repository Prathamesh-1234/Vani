const MAX_PROVIDER_BYTES = 512 * 1024;

export function createProviders({ searchKey, mapsKey, fetcher = fetch, timeout = 5_000, now = () => new Date() }) {
  async function call(url, options) {
    const response = await fetcher(url, {
      ...options,
      redirect: 'error',
      signal: AbortSignal.timeout(timeout),
    });
    if (!response.ok || !response.body || Number(response.headers.get('content-length')) > MAX_PROVIDER_BYTES) {
      await response.body?.cancel().catch(() => {});
      throw new Error('Provider returned an invalid response.');
    }
    const reader = response.body.getReader();
    const chunks = [];
    let size = 0;
    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        size += value.byteLength;
        if (size > MAX_PROVIDER_BYTES) {
          await reader.cancel().catch(() => {});
          throw new Error('Provider response exceeded the size limit.');
        }
        chunks.push(value);
      }
    } finally {
      reader.releaseLock();
    }
    return JSON.parse(Buffer.concat(chunks, size).toString('utf8'));
  }

  function google(url, mask, body) {
    return call(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Goog-Api-Key': mapsKey,
        'X-Goog-FieldMask': mask,
      },
      body: JSON.stringify(body),
    });
  }

  const providers = {};
  if (searchKey) {
    providers.search = async ({ query }) => {
      const url = new URL('https://api.search.brave.com/res/v1/web/search');
      url.search = new URLSearchParams({ q: query, count: '5', safesearch: 'strict' });
      const data = await call(url, { headers: { 'X-Subscription-Token': searchKey, Accept: 'application/json' } });
      return {
        provider: 'Brave Search',
        retrievedAt: now().toISOString(),
        results: (data.web?.results ?? []).slice(0, 5).flatMap((item) => {
          const source = httpsUrl(item.url);
          return source ? [{ title: text(item.title, 200), snippet: text(item.description, 500), source }] : [];
        }),
      };
    };
  }

  if (mapsKey) {
    providers.places = async ({ query }) => {
      const data = await google(
        'https://places.googleapis.com/v1/places:searchText',
        'places.displayName,places.formattedAddress,places.googleMapsUri',
        { textQuery: query, pageSize: 5 },
      );
      return {
        provider: 'Google Maps',
        retrievedAt: now().toISOString(),
        results: (data.places ?? []).slice(0, 5).flatMap((place) => {
          const source = httpsUrl(place.googleMapsUri);
          return source ? [{ title: text(place.displayName?.text, 200), address: text(place.formattedAddress, 300), source }] : [];
        }),
      };
    };

    providers.routes = async ({ origin, destination }) => {
      const data = await google(
        'https://routes.googleapis.com/directions/v2:computeRoutes',
        'routes.distanceMeters,routes.duration',
        { origin: { address: origin }, destination: { address: destination }, travelMode: 'DRIVE' },
      );
      const route = data.routes?.[0];
      const source = new URL('https://www.google.com/maps/dir/');
      source.search = new URLSearchParams({ api: '1', origin, destination, travelmode: 'driving' });
      return {
        provider: 'Google Maps',
        retrievedAt: now().toISOString(),
        results: route && Number.isSafeInteger(route.distanceMeters) && /^\d+(?:\.\d+)?s$/.test(route.duration)
          ? [{ distanceMeters: route.distanceMeters, duration: route.duration, source: source.href }]
          : [],
      };
    };
  }
  return providers;
}

function text(value, limit) {
  return typeof value === 'string' ? value.slice(0, limit) : '';
}

function httpsUrl(value) {
  try {
    const url = new URL(value);
    return url.protocol === 'https:' && !url.username && !url.password ? url.href : null;
  } catch {
    return null;
  }
}
