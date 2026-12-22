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

## Planned resource boundaries

These endpoints are design targets, not implemented functionality:

- `/auth/*` — browser-safe sign-in and session lifecycle.
- `/devices` — authenticated device registration and revocation.
- `/library/*` — provider-neutral metadata and sync cursors.
- `/playlists/*` — playlist metadata and ordered track references.
- `/control-sessions/*` — explicit opt-in remote-control session discovery and commands.

## Contract rules

- IDs are opaque strings; clients must not parse their structure.
- Timestamps are RFC 3339 UTC strings.
- Pagination uses opaque cursors, not offset assumptions.
- Mutating requests accept an idempotency key where retry could duplicate an operation.
- Authentication is not yet enabled; all non-health routes must remain absent until the session model and authorization tests land. PostgreSQL migrations now establish persistence tables, but do not expose authenticated resources.
- Never return provider secrets, refresh tokens, or raw protected stream URLs.
