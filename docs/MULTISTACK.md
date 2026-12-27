# Sonora multi-stack foundation

This repository keeps the Android host native while defining a small shared contract boundary:

- **Kotlin / Android** owns playback, MediaSession, permissions, local storage, and lifecycle-sensitive work.
- **Node.js** provides a local development/API boundary for provider catalog metadata and deterministic download-source selection.
- **React** consumes that API through a headless client and hook. This package contains no screen or visual components, so it does not compete with the separately maintained Android design work.
- **Shared contracts** define provider and advertised quality metadata used by the Node and React layers.

## Local API

Run `npm install`, then `npm run start:api`. The service binds to loopback (`127.0.0.1:4317`) by default. Browser development origins are restricted to an explicit localhost allowlist; pass an `allowedOrigins` list when embedding the server.

- `GET /health` — health status.
- `GET /v1/providers` — configured provider catalog (empty until the native/extension runtime supplies providers).
- `POST /v1/download/resolve` — resolve a preferred provider and manifest-advertised quality.

The API does not load or execute extensions, fetch media, bypass service restrictions, or download protected streams. Provider quality labels come from advertised metadata; when an exact option is unavailable, resolution selects the next eligible advertised source/option and reports that fallback.

## Authentication and transport

- The Node API remains loopback-only by default and does not require a token for that local development mode.
- Binding beyond loopback requires `SONORA_API_TOKEN` (at least 32 characters), `SONORA_TLS_CERT_FILE`, and `SONORA_TLS_KEY_FILE`. The service then starts HTTPS directly; it does not expose bearer credentials over plain HTTP.
- Requests to provider and download-resolution endpoints must include `Authorization: Bearer <token>`. The health endpoint remains unauthenticated.
- The Android `SonoraApiClient` requires an HTTPS origin and a caller-supplied bearer token. It rejects embedded URL credentials, query strings, fragments, and API base paths.
- The React client permits plain HTTP only for localhost development. Remote endpoints must use HTTPS and a bearer token.
- Do not hardcode API tokens in source, BuildConfig, APK resources, or browser bundles. The host application must obtain and store user-provided credentials through an appropriate secure mechanism before constructing the client.

## Integration status

The Android API client now parses provider manifests and download selections and cancels in-flight OkHttp requests when its coroutine is cancelled. It is a transport client, not yet wired to the design/UI layer or a concrete extension runtime. Kotlin remains the owner of playback, MediaSession, extension execution, and file finalization. The Node service still does not execute extensions or download media.
