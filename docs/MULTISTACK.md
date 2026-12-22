# Sonora multi-stack architecture

This document defines the initial boundaries for the Android, web, and API applications in this fork. The original desktop application remains the upstream reference; this architecture does not replace its Rust/GPUI code.

## Applications

| Layer | Stack | Responsibility |
| --- | --- | --- |
| Android | Kotlin, Jetpack Compose, Media3 | Native playback, Android media session, notifications, local files, permissions, offline/device behavior |
| Web companion | React, TypeScript, Vite | Browser-based library and playlist management, account/device screens, and opt-in remote-control UI |
| API | Node.js, TypeScript, Fastify | Versioned HTTP API, authentication/session lifecycle, metadata sync, playlist coordination, and device coordination |

The Android application must remain useful without the API. Network account features are additive.

## Dependency direction

- React talks to the API over HTTPS and never connects directly to provider credentials.
- Android may use the API for account and sync features, but local playback remains native.
- The API owns authorization and synchronization metadata; it is not an audio relay.
- Provider adapters stay behind explicit provider interfaces. The API must not expose provider secrets to browsers.
- Remote control is opt-in, authenticated, device-scoped, and revocable.

## API conventions

- All routes are versioned under `/api/v1`.
- JSON errors use the envelope in [API_CONTRACT.md](./API_CONTRACT.md).
- Opaque IDs and cursor pagination are used across clients.
- Browser CORS allows only the configured web origin.
- Production deployments must terminate HTTPS.
- Health means the API process responds; it does not imply database or provider health.

## Security and product boundaries

- Never commit credentials, signing keys, OAuth client secrets, or production environment files.
- Browser bundles contain public configuration only.
- Never return refresh tokens, provider API keys, DRM material, or raw protected stream URLs.
- No DRM circumvention, protected-stream ripping, or subscription bypass.
- A device must explicitly opt into remote control and be able to revoke its session.

## Current implementation status

Implemented:
- React + TypeScript + Vite application shell with API health status.
- Fastify + TypeScript API process and `GET /api/v1/health`.
- Strict configured-origin CORS and a stable 404 error envelope.
- API app factory and automated HTTP-level tests.

Implemented:
- PostgreSQL connection-pool factory and transactional, advisory-lock-protected migration runner.
- Initial persistence schema for accounts, hashed session-token records, revocable devices, playlists, playlist tracks, and sync cursors.

Not implemented yet:
- User authentication/session issuance, provider account sync, playlist APIs, device-registration endpoints, remote playback commands, or production deployment. The database schema is present, but no live PostgreSQL integration has been exercised in CI.
- A connected React music library or playback experience.

## Local development

Run the API:

```sh
cd server
npm install
npm run dev
```

Run the web companion in another terminal:

```sh
cd web
npm install
npm run dev
```

Run API validation:

```sh
cd server
npm test
```

Build the web client:

```sh
cd web
npm run build
```
