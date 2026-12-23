# Mornye extension-based FLAC downloads: compatibility and implementation plan

Reviewed upstream: https://github.com/mornyeapp/Mornye, `main` (2026-12-23 review).
Related Sonora work: Mornye repository browser and permission-policy drafts (#22 and #23).

## Download source and audio-type selection

Mornye supports a distinct `download_provider` extension type, distributed through decentralized repositories containing `registry.json`. Its README documents installing download extensions, ordering provider priority, selecting a preferred service and quality, falling back between providers, and album/playlist/discography downloads.

Sonora's download picker should label choices using both the **source/provider** and the **audio type/quality** advertised by that provider. Examples of the presentation pattern are `Provider name · FLAC`, `Provider name · MP3`, or the provider's own quality label and description. Do not present a generic quality choice without identifying its source when multiple providers are available.

If the selected audio type is unavailable from the preferred source for a track, Sonora should continue through the eligible download sources in configured provider-priority order and use the next best available source/quality. The UI should communicate that fallback may occur and show the source and audio type actually selected for the download. If no eligible source can provide a supported option, report that the track is unavailable rather than silently claiming a download has started.

The requested source/type is a preference, not a promise that every track exists in that exact combination. The completed file's codec/bit-depth/sample-rate metadata can be shown as additional technical detail; it should not be the central gating rule for the download picker.

## Mornye contract observed

- Manifests declare extension types such as `metadata_provider`, `download_provider`, and `lyrics_provider`.
- Manifest `qualityOptions` advertises quality choices; supported kinds include `lossless`, `lossy`, and `spatial`.
- The provider JS bridge exposes a `download` callback and parses `success`, `file_path`, `already_exists`, `audio_codec`, `bit_depth`, `sample_rate`, `error_message`, `output_extension`, and `requires_container_conversion`.
- The native request includes `track_id`, `quality`, `output_path`, `item_id`, and optional `prepared_context`.
- The Rust extension manager verifies the installed manifest is a `download_provider`, then invokes it in the extension runtime. File placement, post-processing and finalization remain host responsibilities.
- Mornye's native download engine supports progress, cancellation, retry/resume and staged-file publication. Its finalizer probes the actual codec and converts/remuxes when needed.
- Mornye integration tests cover lossless download/finalization and verify measured codec/native FLAC output.

## Sonora status

Sonora's existing Mornye work covers repository discovery/package verification and permission-review groundwork. It does **not** yet include the Mornye JS runtime, download-provider invocation, native download worker, quality-option UI, provider-priority/fallback scheduler, or file finalization. Sonora cannot currently install a Mornye download extension and invoke its download contract.

## Proposed Sonora implementation

1. **Repository/package:** retain decentralized repository and checksum verification; parse extension type, `qualityOptions`, permissions, minimum app version and runtime features.
2. **Runtime:** implement a versioned Rust extension host with a JS runtime and narrow APIs for network, settings, progress, cancellation and file access. Do not execute downloaded extension code in the Android app process or grant unrestricted filesystem/network access. Evaluate an isolated worker and explicit per-extension permissions.
3. **Download contract:** typed request/result for provider ID, provider track ID, selected quality, output target, request ID and prepared context. Keep credentials inside the extension host, never in queue persistence, logs or filenames. Enforce cancellation, concurrency, retry/backoff and output limits.
4. **Source and audio-type semantics:** populate choices from each provider's manifest-advertised `qualityOptions`, and label each with its provider/source plus the provider's audio type/quality label. Apply configured provider priority as fallback when the preferred source cannot provide the selected type for a track. Expose the selected/fallback source and resulting audio type in download details. File codec, bit depth and sample rate may be shown as supplemental technical metadata.
5. **Storage/library:** stage in app-private storage, verify and atomically finalize, then optionally publish to user-selected SAF storage. Index downloads in the local library with duplicate handling and metadata.
6. **Playback:** play finalized files as ordinary local Media3 items. Keep download source, final codec and playback decoder as separate fields.

## Required tests

- Registry/package integrity, unsupported runtime feature, disabled extension.
- Download invocation, invalid quality, provider fallback, auth expiry and cancellation.
- Malicious output path, traversal, oversized file, disk-full and interrupted finalization.
- Preferred-source availability, fallback to the next eligible source, selected type unavailable across all providers, and accurate source/type labels in download history.
- SAF publication, restart recovery, duplicate downloads and MediaStore indexing.
- Physical-device playback of 16-bit/44.1 kHz and 24-bit/96 kHz downloaded FLAC.

## Scope and licensing

This is a clean-room compatibility plan, not a port of Mornye's implementation. Mornye declares LGPL-3.0; any source reuse or dependency needs separate license/linking review. Extension packages need their own trust, permission and source/license checks. No Mornye code has been copied into Sonora.
