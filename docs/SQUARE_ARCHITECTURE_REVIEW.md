# Square repository review for Sonora

Reviewed repository: https://github.com/Lelonio/Square
Reviewed ref: `master` (review snapshot; re-check upstream before implementation).

## Executive summary

Square is a useful architectural reference for a mature Android music client, especially around playback-service ownership, backend abstraction, sleep timers, audio processing, lyrics aggregation and queue/session correctness. It is not a drop-in engine or dependency for Sonora. Its source is GPL-3.0; this review records design observations only and does not copy or adapt Square source code.

## Useful patterns for Sonora

### 1. Keep the playback service as the single playback authority

Square's development notes describe a Compose UI talking through `MediaController` to a service-owned `MediaSession` / `Player`. This keeps notification, lock-screen, Bluetooth and in-app controls on one state source. Sonora already follows the same direction with Media3 and its service-owned queue.

**Sonora follow-up:** continue routing local, Navidrome and Echo queue commands through the MediaSession. Avoid UI-owned duplicate playback state. Provider-specific resolution belongs behind the service's DataSource / source-factory boundary.

### 2. Treat backend selection as a capability-bearing boundary

Square documents a `MusicBackend` seam between its UI/catalogue and distinct Spotify and YouTube Music implementations. Backends that cannot support a feature return an empty/unsupported result rather than making screens branch on provider internals.

**Sonora follow-up:** evolve the current Navidrome and Echo adapters behind provider-neutral catalogue and playback contracts. Represent capabilities explicitly (search, artists, albums, playlists, stream types, lyrics, downloads) and return typed unsupported/error states. Do not pretend every extension supports every operation.

### 3. Sleep timer belongs to playback lifetime, not a screen

Square's sleep timer model distinguishes a monotonic time deadline from stopping at track end. Its service owns the countdown and can fade then pause. The inspected implementation uses elapsed realtime for countdown duration.

**Sonora follow-up:** the existing Sonora service-owned persistent deadline timer is the right baseline. Consider a separately modelled “end of current track” mode and optional fade only after player-volume support is confirmed for each engine. Keep timer state recoverable across service/process recreation; do not copy Square's implementation.

### 4. Audio effects need an explicit processing pipeline

Square applies effects in its own audio path, persists settings and scopes EQ curves by output route. Its documentation notes that platform equalizers vary by device. It also separates features that are actual Media3 playback parameters from engine-specific DSP.

**Sonora follow-up:** do not expose functional EQ/reverb controls until the chosen player path can process audio consistently. First define an engine capability contract and a Media3 AudioProcessor chain for local/provider playback. Echo and remote provider paths must not bypass or silently misreport processing.

### 5. Lyrics are an aggregation subsystem

Square has a lyrics library with multiple source adapters, local lyrics and parsers for timed formats. This is a useful model for keeping lyric retrieval separate from the player UI.

**Sonora follow-up:** keep the existing LRC parser/local-file flow and define a source-neutral lyrics repository. Add providers independently with attribution, caching, cancellation and source-priority policy. Word-synced lyrics should be a distinct capability from line-synced LRC.

### 6. MediaSession queue callbacks deserve dedicated tests

Square's development notes explicitly call out that controller-supplied media items must be resolved by the session callback; otherwise commands can be rejected without the expected playback behavior. It also warns against rebuilding queue state on every position update.

**Sonora follow-up:** add tests around custom provider queue commands, invalid account/song identities, queue transitions, and session-controller interaction. Keep queue reconstruction off high-frequency player callbacks.

## What not to transplant

- Square's Spotify protocol reimplementation and private YouTube Music endpoints are source-specific, carry service-policy and reliability risks, and are not a general-purpose streaming backend.
- Its Rust/librespot engine, Soloist runtime, native audio pipeline and associated patched dependencies are a separate, substantial product architecture. They are not required for Sonora's current Media3/Navidrome/Echo milestone.
- Its UI uses a distinct Liquid Glass visual system; Sonora's design AI owns Sonora's Compose presentation. This review does not propose copying its UI.
- Do not copy source files, snippets, assets, or dependency bundles from Square into Sonora as part of this work.

## Licensing note

Square identifies its license as GNU GPL version 3. Sonora should treat Square as a design/architecture reference only unless the project owner deliberately chooses a compatible licensing strategy after legal review. No Square code has been imported by this review.

## Recommended order

1. Finish and test the provider-neutral MediaSession queue path already being added in this branch.
2. Formalize provider capability and typed failure contracts before adding more providers.
3. Add queue/session callback and stream lifecycle tests.
4. Keep lyrics aggregation as a separate repository/service.
5. Defer DSP/EQ until a real, consistent audio-processing path is implemented.
