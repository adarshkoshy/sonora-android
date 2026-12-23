# Mornye extension-based FLAC downloads: compatibility and implementation plan

Reviewed upstream: https://github.com/mornyeapp/Mornye, `main` (2026-12-23 review).
Related Sonora work: Mornye repository browser and permission-policy drafts (#22 and #23).

## Correction to the earlier FLAC audit

Mornye supports a distinct `download_provider` extension type, distributed through decentralized repositories containing `registry.json`. Its README documents installing download extensions, ordering provider priority, selecting quality, fallback between providers, and album/playlist/discography downloads.

FLAC downloads are therefore possible through compatible Mornye download-provider extensions. The actual source and advertised quality options determine whether a particular track can be downloaded as native FLAC; a repository entry alone does not guarantee FLAC availability.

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
4. **FLAC semantics:** use a manifest-advertised lossless option; do not assume it means FLAC. Probe completed-file codec, bit depth and sample rate. Preserve native FLAC bytes; convert/remux only when valid and requested. Never upsample lossy audio and call it lossless. Display measured quality.
5. **Storage/library:** stage in app-private storage, verify and atomically finalize, then optionally publish to user-selected SAF storage. Index downloads in the local library with duplicate handling and metadata.
6. **Playback:** play finalized files as ordinary local Media3 items. Keep download source, final codec and playback decoder as separate fields.

## Required tests

- Registry/package integrity, unsupported runtime feature, disabled extension.
- Download invocation, invalid quality, provider fallback, auth expiry and cancellation.
- Malicious output path, traversal, oversized file, disk-full and interrupted finalization.
- Native FLAC preservation, FLAC-in-MP4 remux, mislabeled non-FLAC and lossy-source rejection for lossless claims.
- SAF publication, restart recovery, duplicate downloads and MediaStore indexing.
- Physical-device playback of 16-bit/44.1 kHz and 24-bit/96 kHz downloaded FLAC.

## Scope and licensing

This is a clean-room compatibility plan, not a port of Mornye's implementation. Mornye declares LGPL-3.0; any source reuse or dependency needs separate license/linking review. Extension packages need their own trust, permission and source/license checks. No Mornye code has been copied into Sonora.
