# Sonora multi-stack architecture

## Product shape

Sonora has three coordinated application surfaces:

- **Android (Kotlin + Jetpack Compose + Media3):** the primary mobile player, local library, background playback, notifications, and device integrations.
- **Web (React + TypeScript):** a companion client for account/library views, playlist management, and remote-control surfaces. Visual design remains owned by the UI workstream.
- **Backend (Node.js + TypeScript):** the versioned API boundary for identity, account linking, cross-device sync, playlist metadata, and provider coordination.

The Android application must remain useful without the web client or a network connection. Local playback and device-library access stay on-device.

## System boundaries

```text
React web client ─────┐
                      ├── HTTPS /api/v1 ── Node.js API ── persistence / provider adapters
Android client ───────┘                         │
                                                └── device/session coordination
```

- Media3 MediaSession/MediaController remains the Android playback boundary.
- The backend does not proxy, cache, repackage, or export protected provider audio.
- Provider credentials are stored using platform secure storage on Android and a server-side secret store for server-authorized integrations. Never place secrets in browser storage or URLs.
- Web remote control is capability-gated: the Android device must explicitly opt in, authenticate, and advertise an active control session.
- API payloads are provider-neutral. Provider-specific fields stay inside provider adapters.
- Shared contracts are documented in `docs/API_CONTRACT.md`; clients must tolerate additive response fields.

## Initial implementation scope

This foundation adds independently runnable React and Node projects and a health endpoint. It deliberately does not pretend that login, sync, provider streaming, or remote playback already work. Those require separately reviewed security and lifecycle designs.

## Technology choices

| Layer | Technology | Responsibility |
| --- | --- | --- |
| Android | Kotlin, Compose, Media3 | Native playback and device integration |
| Web | React, TypeScript, Vite | Companion client |
| API | Node.js, TypeScript, Fastify, Zod | HTTP API and validation |
| Contracts | OpenAPI 3.1 | Stable cross-client API definitions |

## Delivery sequence

1. Establish web/API scaffolds and contract versioning.
2. Add identity, sessions, and device registration with threat-model review.
3. Add provider-neutral library and playlist sync.
4. Add opt-in remote-control sessions through the Android MediaSession bridge.
5. Add provider adapters only after API/terms and credential-handling review.

## Non-goals

No DRM circumvention, protected-stream extraction, subscription bypass, or unsupported private APIs. Offline downloads are not implied by account sync. A provider must explicitly permit each capability before it is exposed.
