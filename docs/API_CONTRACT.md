# Sonora API contract

Base path: `/api/v1`

The API is HTTPS-only outside local development. JSON request and response bodies use UTF-8. Errors use a consistent envelope:

```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "The request is invalid",
    "requestId": "opaque-request-id"
  }
}
```

## Initial endpoint

### GET /health

Returns process health only; it does not imply database, provider, or device connectivity.

```json
{
  "status": "ok",
  "service": "sonora-api",
  "apiVersion": "v1"
}
```

## Authentication and devices

All endpoints below require the PostgreSQL migrations to be applied and `DATABASE_URL` configured.

- `POST /auth/register` — accepts `email`, `password` (12–128 characters), and optional `displayName`; creates an account and returns a 30-day opaque bearer token.
- `POST /auth/login` — accepts `email` and `password`; returns a new bearer token.
- `GET /auth/me` — returns the authenticated account.
- `POST /auth/logout` — revokes the current bearer session.
- `GET /devices` — lists active devices owned by the authenticated account.
- `POST /devices` — registers a device using `name` and `platform` (`android`, `web`, or `desktop`).
- `DELETE /devices/:deviceId` — revokes a device owned by the authenticated account.

Send the token in the `Authorization: Bearer <token>` header. Registration and login are rate-limited to five requests per minute per client IP. Passwords are stored as scrypt-derived hashes; session tokens are random opaque values and only their SHA-256 digests are persisted. Logout revokes the presented session. Access tokens currently have a 30-day lifetime; refresh-token rotation and email verification are not implemented.

## Planned resource boundaries

These endpoints are design targets, not implemented functionality:

- `/library/*` — provider-neutral metadata and sync cursors.
- `/playlists/*` — playlist metadata and ordered track references.
- `/control-sessions/*` — explicit opt-in remote-control session discovery and commands.

## Contract rules

- IDs are opaque strings; clients must not parse their structure.
- Timestamps are RFC 3339 UTC strings.
- Pagination uses opaque cursors, not offset assumptions.
- Mutating requests accept an idempotency key where retry could duplicate an operation.
- Authentication and device endpoints are implemented when PostgreSQL is configured. Without `DATABASE_URL`, auth endpoints return `503 AUTH_UNAVAILABLE`; the health endpoint remains available.
- Never return provider secrets, refresh tokens, or raw protected stream URLs.
