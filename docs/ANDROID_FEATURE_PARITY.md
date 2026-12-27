# Sonora Android — Desktop Feature Parity Matrix

**Status date:** 2026-12-22  
**Android branch reviewed:** `docs/sonora-android-ui-handoff`  
**Purpose:** Track functional parity with upstream desktop Sonora without assuming that desktop-only architecture or APIs can be copied into Android.

## Status definitions

- **Implemented** — evidenced in the Android repository's current source or Android README.
- **Partial** — a limited Android equivalent exists, but desktop behavior or scope is broader.
- **Not started** — no implementation evidence found in the reviewed Android source.
- **Needs investigation** — desktop capability exists, but Android feasibility, supported APIs, licensing/terms, or desired behavior must be established before commitment.

This is a source review, not device QA. “Implemented” does not imply physical-device validation or production readiness. The Mornye integration branch is not a release claim until its dependency PRs and emulator/device checks pass.

## Executive summary

Android currently implements a native local-library playback foundation: MediaStore discovery and refresh, Media3 background playback, Home/Search/Library, favourites, playlists, mini-player, Now Playing, queue management, shuffle/repeat, and playback-state restoration.

It does **not** currently demonstrate desktop-level multi-provider streaming, cross-provider search, synchronized lyrics, advanced audio output/equalizer, casting and collaborative listening, scrobbling, or desktop customization/integration breadth. Mornye extension import, advertised download-provider discovery, a source-ID download form, foreground queue execution and queue status UI are now present on the integration branch; online search-to-download handoff and real-extension/device validation remain outstanding.

The target is feature parity where supported, with Android-native interaction patterns and explicit platform constraints. Do not claim parity merely because a screen or control is present.

## Feature matrix

| Area | Desktop Sonora capability | Android status | Evidence / next work |
|---|---|---|---|
| Local music | Browse and play local files | **Implemented** | MediaStore discovery, mounted external volumes, metadata/artwork, observer-based refresh. Validate permissions, large libraries, removable storage and file changes on devices. |
| Background playback | Persistent playback and system media controls | **Implemented** | Media3 ExoPlayer + MediaSessionService, audio focus and becoming-noisy handling. Complete device/OEM notification and lock-screen QA. |
| Playback queue | Select, remove, reorder, clear, restore queue | **Implemented** | Queue viewer, current-track indication, move up/down, clear confirmation, state restoration. Validate edge cases and process death on devices. |
| Basic transport | Play/pause, previous/next, seek | **Implemented** | Mini-player and full player use MediaController. Verify behavior with empty queues and unavailable commands. |
| Shuffle and repeat | Shuffle and repeat modes | **Implemented** | Media3 shuffle and repeat off/one/all. Verify state across service restoration and external controls. |
| Home / Search / Library | Browse and find music | **Partial** | Android has Home, Search and local Library. Search scope and entity navigation are local-library oriented; no cross-provider catalog. |
| Albums and artists | Browse artist and album pages | **Partial** | Local album/artist browsing and artwork exist. Desktop metadata depth, related content, provider pages and richer discography are absent or unverified. |
| Favourites | Like/save tracks | **Partial** | Locally persisted favourites exist. Not synchronized with streaming-provider accounts. |
| Playlists | Create, play, add tracks, delete | **Partial** | Local playlists persist on device. Rename, richer editing, provider playlist synchronization, import/export and smart playlists are not evidenced. |
| Streaming providers | Spotify, Apple Music, YouTube Music, Deezer, Tidal, Jellyfin, Plex, Subsonic/Navidrome and others | **Not started** | No Android provider/account implementation found in reviewed source. Design a provider abstraction and validate each provider's official API, authentication and playback terms before implementation. |
| Provider account management | Sign-in, account switching, provider settings and offline mode | **Not started** | No provider account flow found. |
| Cross-provider search | Search services and local music together | **Not started** | Current Android search is local-track based. Requires provider integration and normalized result model. |
| Mornye downloads | Import supported Mornye packages, inspect advertised provider qualities, queue downloads and save output | **Partial** | Integration branch adds package import, enabled-provider/quality discovery, source-ID download form, dedicated dataSync foreground service, cancellation/progress/queue UI and MediaStore publication. Remote search handoff, real extension fixture execution, process-death queue persistence and physical-device QA remain outstanding. Never bypass DRM or export protected streams. |
| Offline mode / cache | Offline library and played-track cache | **Partial** | Device-local files are playable without a streaming account. Provider downloads, cache policy and desktop-style offline mode are absent. |
| Lyrics | Plain, line-synced and word-synced karaoke lyrics; background vocals and romanization | **Not started** | No Android lyrics data/source/UI implementation found. Requires source/provider strategy, timing model, caching and accessible lyric rendering. |
| Lyrics sources and preferences | Multiple lyric sources, priority, local LRC/TTML | **Not started** | No source selection or preference UI found. |
| Parametric equalizer | Multi-filter EQ, profiles, AutoEQ, device rules and visualization | **Not started** | No EQ implementation found. Investigate Android audio effects support and device compatibility; avoid promising bit-perfect output where the platform/audio path cannot guarantee it. |
| Audio quality / output | Hi-res/lossless, sample-rate matching, output selection, signal path | **Needs investigation** | Media3 baseline exists, but advanced output routing and desktop sound controls are not evidenced. Build a capability matrix by Android version, codec, device and provider. |
| Gapless playback / normalization | Gapless playback and audio normalization | **Needs investigation** | Not documented in Android README. Verify Media3 configuration and source support before marking complete. |
| Sleep timer | Stop playback after a chosen duration | **Not started** | No timer UI or service-level stop scheduling found. |
| Internet radio | Stations, stream URLs and playlist import | **Not started** | No radio feature found. Requires stream compatibility, metadata handling and station persistence. |
| Casting / remote devices | Cast to TVs/speakers, Spotify Connect and server devices | **Not started** | No Android cast/device routing UI found. Investigate Cast SDK and provider-specific device APIs independently. |
| Collaborative listening | Sonora Sessions and Spotify Jams | **Not started** | No session/join/invite implementation found. Requires protocol and provider feasibility review. |
| Scrobbling | Last.fm, ListenBrainz, Libre.fm, Maloja, teal.fm | **Not started** | No scrobbling integration found. Define listen thresholds, deduplication, privacy controls and provider attribution. |
| Social integrations | Discord Rich Presence and related account links | **Not started** | Desktop-specific Rich Presence does not translate directly; evaluate Android share/notification alternatives only if desired. |
| Metadata and tag editor | Track metadata, tags and local tag editing | **Not started** | MediaStore metadata is read for display. No tag editor or rich track-details surface found. |
| Playlist formats | M3U import/export and playlist file handling | **Not started** | No playlist-file import/export flow found. |
| New releases / recommendations | Followed-artist releases, recommendations and radio | **Not started** | No provider-backed discovery or recommendation feed found. Avoid fabricating content in UI. |
| Themes and appearance | Themes, fonts, icon packs, transparency/blur, visualizer | **Partial** | Android has a Sonora dark theme and tokenized palette. Desktop customization breadth is not implemented. Keep Android-native settings and respect contrast/accessibility. |
| Keyboard shortcuts / command line | Custom shortcuts, CLI and control socket | **Not started** | Desktop-first capabilities. Consider Android keyboard shortcuts for tablets/physical keyboards; CLI/control socket is not an Android parity requirement by default. |
| Localization / accessibility | Desktop localization and accessibility behavior | **Partial** | Android has TalkBack labels and semantics in recent UI work. Translation coverage, font scaling, switch access and broader accessibility QA remain. |
| Diagnostics / updates | Logs, troubleshooting, app updates | **Partial** | Android build workflow and debug artifacts exist. User-facing diagnostics and production update/release path need separate design. |

## Recommended delivery sequence

### P0 — Stabilize the Android foundation
1. Complete physical-device QA for local discovery, permissions, playback restoration, notifications, lock screen, queue operations and audio focus.
2. Add automated tests for library mapping, playlist persistence, queue behavior and playback-state restoration.
3. Define a normalized domain model for tracks, albums, artists, playlists, providers and playback capabilities without changing the existing MediaController boundary.
4. Add explicit loading, empty, permission-denied, error and unsupported-capability states.

### P1 — Complete local-library parity
1. Playlist rename and robust editing.
2. M3U/M3U8 import/export where Android file access and formats permit.
3. Rich local track details and metadata editing, with safe file-write permissions.
4. Lyrics for local embedded tags and sidecar LRC files.
5. Sleep timer and playback normalization/gapless behavior after technical validation.

### P2 — Provider architecture and first integration
1. Audit upstream provider architecture and each provider's official Android/API terms.
2. Define provider authentication, token storage, account switching, normalized catalog models and capability reporting.
3. Select one provider for a narrow end-to-end proof of concept; do not promise all providers simultaneously.
4. Add provider-aware search, library, playlists and playback only after the proof of concept validates supported playback.
5. Never implement stream ripping, DRM circumvention, protected-content export or subscription bypass.

### P3 — Advanced playback and discovery
1. Lyrics source model and synchronized lyric UI.
2. EQ feasibility prototype and device compatibility matrix.
3. Downloads/offline support only where provider terms and APIs explicitly allow it.
4. Radio, casting and remote device control.
5. Scrobbling and collaborative listening.

### P4 — Customization and parity polish
1. Android-native theme, font and icon preferences.
2. Tablet/foldable layouts and physical keyboard shortcuts.
3. Diagnostics, localization and full accessibility verification.

## Architecture constraints

- Keep the Android app native: Kotlin, Jetpack Compose and Media3.
- Keep `MediaController` / MediaSession as the single playback command and state boundary. Do not add a competing UI playback state machine.
- Keep provider credentials in secure platform storage; never commit secrets or tokens.
- Provider integrations must use supported official APIs and comply with account/subscription terms.
- Do not port Rust/GPUI desktop UI components into Android.
- Do not mark a feature complete based only on a visual control; require working data, behavior, persistence where applicable, tests and QA.
- Mark platform-specific features as adapted or not applicable rather than forcing literal desktop parity.

## Definition of done for a parity item

A feature may move to **Implemented** only when:
1. The Android behavior is defined and matches the intended user outcome.
2. The UI is connected to real Android/provider data and real operations.
3. Loading, empty, error, permission and unsupported states are handled.
4. Relevant automated tests pass.
5. Physical-device QA covers supported Android versions and form factors.
6. Accessibility semantics and large-font behavior are checked.
7. Documentation and this matrix are updated with evidence.

## Sources reviewed

- Upstream desktop project: https://github.com/sonorahq/sonora
- Current desktop product feature overview: https://sonorahq.org/
- Desktop documentation index: https://sonorahq.org/docs
- Desktop changelog: https://sonorahq.org/changelog
- Android implementation README: https://github.com/adarshkoshy/sonora-android/blob/docs/sonora-android-ui-handoff/android/README.md
- Android UI handoff: [ANDROID_UI_DESIGN_SPEC.md](./ANDROID_UI_DESIGN_SPEC.md)
