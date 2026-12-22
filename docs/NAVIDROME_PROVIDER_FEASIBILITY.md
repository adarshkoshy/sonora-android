# Navidrome / OpenSubsonic provider feasibility

**Decision: recommend Navidrome as Sonora's first end-to-end provider proof of concept, limited to user-managed/self-hosted music servers.** This is not a recommendation to use Spotify or another commercial streaming service as the first provider.

## Why this is feasible

Navidrome documents compatibility with Subsonic API 1.16.1 plus OpenSubsonic extensions. The documented API supports JSON responses, POST form requests, server capability discovery, catalog browsing, search, playlists, and media streaming. A reverse-proxy base path is supported.

Official references:
- Navidrome API compatibility and implementation notes: https://www.navidrome.org/docs/developers/subsonic-api/
- OpenSubsonic API documentation: https://opensubsonic.github.io/docs/

The existing Sonora provider foundation already has:
- HTTPS-only server URL validation, including reverse-proxy base paths.
- API-key encryption using Android Keystore AES-GCM.
- POST form authentication (API key is not put in the request URL).
- Unauthenticated OpenSubsonic extension discovery and authenticated ping, artist/album browsing and song search.
- Opaque queue URIs (sonora-provider://...) so credential-bearing URLs are not persisted.
- A Media3 resolving data-source prototype that creates an ephemeral stream POST body at request time.

This is a useful fit for a native Media3 client and avoids depending on an undocumented consumer-service endpoint.

## Authentication and account model

Navidrome recommends per-player API keys. A user creates/revokes the key in the Navidrome web UI. Keys do not expire automatically; users must be able to remove the stored key from Sonora and revoke it server-side.

Implementation requirements:
1. Ask for a server HTTPS base URL and API key; do not collect or retain the user's Navidrome account password.
2. Store the API key only in the Android Keystore-backed encrypted store.
3. Send API keys only in HTTPS POST form bodies. Never include them in URLs, MediaItem URIs, logs, analytics, crash reports, or saved playback state.
4. Use a stable Sonora client identifier/User-Agent so the server recognizes the same player.
5. Use a distinct API key per Sonora device/player where the server supports per-player settings.
6. Do not automatically retry failed authentication; show a clear reconnect/re-enter-key state.

## Playback constraints

The Navidrome stream endpoint returns the original file by default unless server/player transcoding rules apply. The server may also transcode based on player settings and bitrate parameters. Clients must inspect response Content-Type and range behavior; seek support differs between original files and transcoded streams.

Before exposing playback as supported, verify:
- Media3 can consume the returned response and server-selected content types.
- Byte-range requests and seeking work for original media.
- Transcoded streams use the server's documented offset/seek behavior.
- Credentials are attached to every required request, including range/seek requests, without leaking into persisted URIs.
- HTTP redirects are rejected or revalidated against the configured HTTPS origin.
- Network timeouts, response size and error mapping are bounded.
- The app never downloads protected content or bypasses a provider's access controls.

## Rights and terms boundary

Navidrome is a user-operated music server, not a licensed catalog service that grants Sonora rights to distribute music. The initial integration must be framed as connecting to a server the user controls and is authorized to access. Sonora must not provide a public relay, shared catalog, stream-ripping feature, or protected-content export. The user/server operator remains responsible for having rights to the media they make available.

This feasibility assessment is not legal advice and does not replace review of the server operator's deployment terms or the rights attached to their content.

## Why not Spotify as the first provider

Spotify's official Developer Policy contains restrictions material to Sonora's proposed product shape, including restrictions on replicating or replacing Spotify's core user experience without prior written permission, integrating Spotify streams/content with another service, and certain non-interactive streaming uses. Spotify's Web API playback control also requires Premium and is not the same as granting a third-party app a general-purpose audio stream.

Official references:
- https://developer.spotify.com/business/documentation/policy
- https://developer.spotify.com/business/documentation/terms
- https://developer.spotify.com/personal/documentation/web-api/reference/start-a-users-playback

Therefore, do not treat Spotify Web API playback control as a source of audio that Sonora can play through its own Media3 pipeline. Any future Spotify integration needs a separately scoped, policy-compliant use case and, where required, written approval.

## Recommended staged delivery

### Stage 1 — Connection and capability validation
- Add a Settings connection flow for a user-managed Navidrome server.
- Validate HTTPS URL and reverse-proxy base path.
- Discover OpenSubsonic extensions before sign-in.
- Validate the API key with ping and retrieve the server identity/version.
- Show connection state and actionable errors; provide disconnect/revoke instructions.

### Stage 2 — Read-only catalog
- Browse artists/albums and search songs.
- Normalize provider IDs as opaque strings; never coerce them to integers.
- Cache only non-sensitive catalog metadata with explicit invalidation.
- Keep local and remote results distinguishable.

### Stage 3 — Media3 playback
- Resolve opaque provider queue URIs at request time.
- Validate the configured HTTPS origin for every request and redirect.
- Test byte ranges, seeking, transcoding, audio focus, background playback and service restoration.
- Do not persist credential-bearing request bodies or provider URLs in queue snapshots.

### Stage 4 — Account-aware features
- Add provider playlists only after verifying server permissions and ownership.
- Add scrobbling only with explicit user opt-in and a documented duplicate-submission policy.
- Downloads/offline are out of scope for the first POC; evaluate only against the server's documented endpoint, user permissions, storage policy and applicable rights.

## Acceptance criteria for calling the POC supported

- Connect/disconnect and credential rotation are tested.
- Catalog browsing and search use real server responses.
- Media3 plays authorized server media in foreground and background.
- Seeking and supported transcode behavior are tested against at least two Navidrome server configurations.
- Credentials do not appear in URLs, persisted queue state, logs or crash output.
- Errors, unsupported endpoints and server capability differences are visible to the user.
- Automated tests pass and physical-device QA is recorded.

**Current status:** provider foundation only. No end-to-end connection UI or verified remote playback is claimed yet.
