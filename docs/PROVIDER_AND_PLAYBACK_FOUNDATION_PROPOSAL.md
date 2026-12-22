# Sonora Android — Provider and Playback Foundation Proposal

**Status:** Proposal only; no provider credentials, UI, or playback code added.
**Base:** `docs/sonora-android-ui-handoff`
**Date:** 2026-12-22

## Recommendation

Use **Navidrome via Subsonic/OpenSubsonic** as the first provider proof of concept. Keep the adapter protocol-oriented so other compatible servers can be added later, but validate Navidrome first rather than claiming universal Subsonic compatibility.

Why this first:
- Navidrome documents Subsonic API 1.16.1 and its OpenSubsonic extensions, including a capability-discovery endpoint.
- Its documented API supports API-key authentication; Navidrome recommends API keys over the legacy token/salt or password modes.
- The documented feature set includes catalog browsing/search, stream endpoints, playlists, favourites, lyrics from embedded/external sources and radio endpoints.
- This is a self-hosted server integration, not a subscription streaming integration, and avoids the licensing/approval complexity of commercial streaming providers for the first proof of concept.

Official references:
- https://www.navidrome.org/docs/developers/subsonic-api/
- https://www.navidrome.org/docs/overview/
- https://www.opensubsonic.net/

## Proposed POC scope (subject to product-owner approval)

### In scope
1. Add a provider/account model that identifies provider type, account ID, display name, server base URL, connection state and last error without storing credentials in ordinary preferences.
2. Add a Navidrome adapter using documented Subsonic/OpenSubsonic endpoints only.
3. Validate the server URL and call `getOpenSubsonicExtensions` before sign-in; report advertised capabilities instead of assuming them.
4. Sign in with a Navidrome API key. Prefer POST form bodies for authenticated requests where supported; redact credentials from logs, crash reports and analytics.
5. Read-only catalog POC: ping, get music folders, album/artist browsing, search3 and track metadata/artwork.
6. Play a selected track through the existing Media3 ExoPlayer/MediaSession service. MediaController remains the only playback command/state boundary.
7. Explicit connection states: disconnected, connecting, connected, authentication failed, server unavailable, unsupported API, and permission/configuration error.
8. Unit tests with mocked HTTP responses; no real user server or secret in CI.

### Out of scope for first POC
- Spotify/Apple Music/YouTube Music/Tidal/Deezer accounts or playback.
- Downloads/offline caching of provider content.
- Provider playlist editing or synchronization until playback and account lifecycle are stable.
- Server administration, user management, jukebox control, shares or any undocumented Navidrome native API.
- Generic compatibility claims for every Subsonic server.

## Critical playback/security design issue

Current `PlaybackService.persistPlayerState` serializes each MediaItem's local URI to ordinary SharedPreferences. Subsonic stream authentication commonly uses request parameters. Do **not** place API keys, passwords, token/salt values or signed credential-bearing URLs in a MediaItem URI, queue persistence, logs or exported diagnostics.

Before enabling provider playback, implement a credential-free media identity and a provider-aware Media3 DataSource/request layer that resolves account credentials at request time from secure storage. Persist only opaque provider/account/track identifiers and non-sensitive metadata. Confirm process-death restoration and token rotation behavior in tests. If this cannot be done cleanly without violating the MediaController contract, stop and revise the design rather than shipping a credential-bearing URI.

## Credential storage

- Use Android Keystore-backed encryption for provider secrets; store ciphertext in app-private storage/DataStore.
- Never store credentials in source control, BuildConfig, ordinary SharedPreferences, media IDs, MediaItem URIs or logs.
- Require HTTPS by default. Any opt-in HTTP/LAN exception must be explicit, visibly warned, and scoped to the configured host.
- Support disconnect/revoke by deleting the stored secret and invalidating in-memory clients.
- Avoid automatic retry loops on authentication failures; Navidrome documents rate limiting for failed logins.

## Spotify comparison

Spotify's Android App Remote SDK controls the Spotify app running on the device; it is not a standalone Sonora-owned streaming engine. It also has provider-specific policy and app-install/login requirements. It may be evaluated later as a remote-control integration, not selected as the first independent playback provider.

References:
- https://developer.spotify.com/business/documentation/android
- https://developer.spotify.com/terms

## Parallel local-first work

These tasks can proceed independently of provider approval:
1. Local LRC parser: timestamps, multiple timestamps per line, offset, malformed-line tolerance, UTF-8/BOM handling.
2. Timed lyric domain model and repository interface, with local embedded/sidecar sources only.
3. Playback-position synchronization driven from MediaController position; lifecycle-aware polling and no second playback state machine.
4. Sleep timer in a service-safe component that issues stop/pause through the existing MediaController and survives screen navigation. Decide whether timer survives process death before implementation.
5. Capability assessment for normalization, gapless, output routing and EQ before exposing controls.

## Decision requested

Approve or reject **Navidrome/Subsonic OpenSubsonic** as the first provider POC. If approved, implement the scoped account/catalog/stream vertical slice with secure request-time credential injection. No provider UI is included in this engineering proposal.
