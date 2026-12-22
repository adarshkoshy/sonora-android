# Android parity implementation plan

This plan separates features that can be implemented on Android from features that require external provider rights, service APIs, or a new backend. A UI control is not considered implemented until it is connected to real behavior and tested.

## Downloads and offline playback

**Feasible scope**
- Local MediaStore files already play offline.
- For a user-managed Navidrome server, the documented Subsonic-compatible API includes a download endpoint. Availability depends on server configuration and user role.
- A later Navidrome-specific download feature could download only media the connected server explicitly permits, after checking the user's download capability and available storage.

**Boundaries**
- Do not cache, export or download content from commercial providers unless their official API and terms explicitly permit it.
- Do not bypass DRM, subscriptions, geo-restrictions or server permissions.
- Use SAF or app-private storage, show storage usage, support cancellation/resume and verify file integrity.
- Offline state must distinguish local files from provider-authorized downloaded files.

**First implementation:** no provider downloads in the initial Navidrome POC. Validate remote streaming first.

## Casting and remote playback

**Feasible scope**
- Android can integrate with supported Cast receivers through Google's Cast SDK, or expose compatible system media routes where supported.
- Sonora would need a distinct remote-playback route, device discovery/selection, route lifecycle handling and UI state for connecting/disconnecting.

**Blockers and constraints**
- Casting to a receiver requires that the receiver can reach the media source and authenticate. A credential-bearing Navidrome URL must never be embedded in a Cast load request or shared receiver logs.
- Provider-specific remote-control APIs (for example Spotify Connect) are separate from generic Android casting and must be assessed independently.
- Do not claim arbitrary DLNA, AirPlay or Spotify Connect support from Android's generic audio-output routing.

**First implementation:** feasibility spike only after local and Navidrome playback are stable; begin with one documented Cast receiver path and a credential-safe media handoff design.

## Internet radio

**Feasible scope**
- Media3 can play user-supplied HTTPS audio streams as a distinct source type.
- A radio station model can store station name, stream URL, optional homepage/logo and user tags.
- ICY metadata and reconnect behavior can be added where the stream server exposes compatible metadata.

**Constraints**
- Do not silently fetch arbitrary URLs from imported M3U entries. Validate schemes, reject embedded credentials, and apply network protections before opening streams.
- Support redirects only after revalidating the final HTTPS destination.
- No built-in station catalogue is claimed until a lawful, maintained source is selected.

**First implementation:** user-managed station URLs, with a separate radio catalogue and stream metadata model; keep this separate from local-library M3U import.

## Scrobbling

**Feasible scope**
- Navidrome supports Subsonic/OpenSubsonic scrobble/reportPlayback operations. Its documentation describes how the client determines when a track counts as played and warns against submitting the same play through both mechanisms.
- A provider-neutral listen event model can record track identity, start/stop times, position and source.

**Constraints**
- Make scrobbling opt-in, visible and independently configurable per destination.
- Deduplicate submissions across online/offline playback and prevent duplicate reports when a track completes or is replayed.
- Last.fm, ListenBrainz and other destinations each require their own API/authentication and terms review.
- Do not submit local listening history without explicit user consent.

**First implementation:** Navidrome playback reporting only after remote playback is stable; separate external scrobble services remain later integrations.

## Collaborative Sessions

**Required architecture**
- A Sonora-owned realtime backend with authenticated rooms, invitations, participant presence, host election and reconnect handling.
- A playback synchronization protocol with sequence numbers, authoritative host timeline, drift correction, pause/seek/track-change events and stale-event rejection.
- Privacy controls, room access/expiry, abuse reporting and server-side rate limits.

**Provider boundary**
- A shared session can synchronize local files only when participants have matching accessible content, or coordinate supported provider playback where each provider permits it.
- Sonora must not relay protected audio or imply that one user's subscription grants playback rights to other participants.
- Spotify Jams or other provider-native group features are not interchangeable with a Sonora-owned session protocol.

**First implementation:** local-file session prototype using a Sonora backend, before any provider-backed shared listening.

## Recommended order

1. Stabilize the current reference UI + playback integration and complete device QA.
2. Finish local playlist rename/edit and M3U import/export UI with safe MediaStore/SAF location resolution.
3. Complete the Navidrome connection, catalog and Media3 streaming proof of concept.
4. Add optional Navidrome reporting/scrobbling.
5. Prototype radio with user-supplied HTTPS streams.
6. Run a Cast SDK spike with an explicit credential-safe receiver design.
7. Design and threat-model a Sonora Sessions backend.
8. Add provider-authorized offline downloads only after rights, capabilities and storage behavior are verified.

## Definition of done

Each feature needs real data and operations, loading/error/empty/unsupported states, permission and privacy handling, automated tests, documentation, accessibility checks and physical-device QA. Until those gates pass, keep it marked partial, experimental or not started.
