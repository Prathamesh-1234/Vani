# Vani online tools gateway

Requires Node.js 22 or later. Run npm ci and npm test for local verification. Tests use loopback HTTP, signed fixture tokens, and fake responses. They make no provider calls.

The server defaults to 127.0.0.1:8080. Set VANI_OIDC_ISSUER, VANI_OIDC_AUDIENCE, and VANI_JWKS_URL for the selected identity provider. Access tokens must be RS256 bearer tokens with an expiry, issue time, and the vani.tools scope. Use HTTPS at the production ingress. Set VANI_BRAVE_SEARCH_KEY or VANI_GOOGLE_MAPS_KEY only after provider approval. Keys remain on the server. Without a key the corresponding operation is disabled.

| Endpoint | JSON arguments |
|---|---|
| POST /v1/search | query, consent |
| POST /v1/places | query, consent |
| POST /v1/routes | origin, destination, consent |
| GET /healthz | None |

Send consent as boolean true for an individually authorized request. Only the listed arguments are forwarded. Results include the provider, retrieval time, and source URLs. Treat upstream text as data. The gateway never fetches a URL supplied by a client or runs a request derived from a search result.

The rate limiter is per authenticated subject and per process. For a multi-instance deployment, use a shared quota and enforce provider limits at the edge. Live provider contracts, user authentication from Android, provider data and billing terms, and deployment remain release dependencies.
