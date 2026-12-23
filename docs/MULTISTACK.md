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

## Integration status

This is a contract/API foundation, not a completed Android bridge. The next step is wiring the Android host's provider runtime to this local contract through a narrowly scoped, authenticated bridge, then exercising it with integration tests. The API is loopback-only by default and must not be exposed on a network interface without an explicit authentication and transport design.
