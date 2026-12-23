# Mornye extension-based FLAC downloads: compatibility and implementation plan

Reviewed upstream: https://github.com/mornyeapp/Mornye, `main` (2026-12-23 review).
Related Sonora work: Mornye repository browser and permission-policy drafts (#22 and #23).

## Correction to the earlier FLAC audit

The statement that Sonora has no extension-based download path was too broad. Mornye currently supports a distinct `download_provider` extension type, distributed through decentralized repositories containing `registry.json`. Mornye's README documents installing download extensions, ordering provider priority, selecting quality, fallback between providers, and album/playlist/discography downloads.

This means FLAC downloads can be enabled through compatible Mornye download-provider extensions. The extension's actual source and advertised quality options determine whether a particular track can be downloaded as native FLAC; a repository entry alone does not guarantee FLAC availability.

## Current Mornye contract observed

- Extension manifests may declare `type: ["download_provider"]` (separate from `metadata_provider` and `lyrics_provider`).
- Manifest `qualityOptions` advertises provider quality choices. Mornye's manifest model recognizes quality kinds `lossless`, `lossy`, and `spatial`.
- The provider JS bridge exposes a `download` callback and parses fields including `success`, `file_path`, `already_exists`, `audio_codec`, `bit_depth`, `sample_rate`, `error_message`, `output_extension`, and `requires_container_conversion`.
- The native request shape includes `track_id`, `quality`, `output_path`, `item_id`, and optional `prepared_context`.
- Mornye's Rust extension manager checks that the installed manifest actually has `download_provider`, then executes the provider in its extension runtime. File placement, post-processing and finalization remain host responsibilities.
- Mornye has a native download engine with progress, cancellation, retry/resume and staged-file publication. It also has lossless-container finalization logic that probes the actual codec and converts/remuxes when needed rather than trusting a file extension.
- Mornye's integration tests include a lossless download/finalization test which verifies the measured codec and native FLAC output.

## Sonora status

Sonora's existing Mornye work covers repository discovery/package verification and a permission review foundation. It does **not** yet include the Mornye JS runtime, download-provider invocation, native download worker, quality-option UI, queue/fallback scheduler, or file finalization. Therefore Sonora cannot currently install a Mornye download extension and invoke its download contract to produce a FLAC file.

The previous FLAC audit should be read as describing the current Sonora implementation, not a limitation of the Mornye extension ecosystem.

## Proposed Sonora implementation

1. **Repository and package layer**
   - Retain the existing decentralized repository and package/checksum verification work.
   - Parse the manifest's extension types, `qualityOptions`, permissions, minimum app version and required runtime features.
   - Label metadata, lyrics and download providers separately; do not treat all extensions as playback sources.
2. **Runtime boundary**
   - Implement a versioned Rust extension host with a JavaScript runtime and narrow host APIs for network, settings, progress, cancellation and file access.
   - Do not execute downloaded extension code in the Android app process or grant unrestricted filesystem/network access. Evaluate an isolated worker process and explicit per-extension permissions.
   - Validate all callback inputs/outputs and enforce time, memory, request and output-file limits.
3. **Download contract**
   - Introduce a typed request/result contract equivalent to Mornye's download provider shape: provider ID, provider track ID, selected quality, output target, request/item ID and prepared context.
   - Keep provider credentials and extension settings inside the extension host; never put secrets in queue persistence, logs, filenames or public MediaSession metadata.
   - Support cancellation, bounded concurrency, progress, retry/backoff and safe partial-file cleanup.
4. **FLAC quality semantics**
   - Use a manifest-advertised lossless option where present; do not assume every provider's `LOSSLESS` label means FLAC.
   - Probe the completed file's actual codec, bit depth and sample rate. A `.flac` suffix is not proof of FLAC.
   - If the provider returns native FLAC, preserve bytes and correct extension. If it returns a lossless codec in another container, only convert/remux when technically valid and the user selected FLAC output; record that conversion occurred.
   - Never upsample lossy source audio and call it lossless. Display measured quality, not requested quality.
5. **Storage and library**
   - Stage into app-private storage, verify and atomically finalize, then publish to a user-selected SAF tree if requested.
   - Add downloaded-file records to the local library with stable identity, duplicate handling, metadata and artwork.
   - Support pause/resume only where transfer/provider contract safely supports it; extension callback cancellation must be deterministic.
6. **Playback**
   - Play finalized files as ordinary local Media3 items. This is independent of online Echo streaming and Navidrome streaming.
   - Keep provider download source, final file codec and playback decoder as separate capability/result fields.

## Required tests

- Registry manifest and package integrity; unsupported runtime feature and disabled extension.
- Download provider invocation, invalid/missing quality, unavailable track, provider fallback, auth expiry and cancellation.
- Malicious output path, path traversal, symlink/URI escape, oversized file, disk-full and interrupted finalization.
- Native FLAC preservation, FLAC-in-MP4 remux/conversion, non-FLAC mislabeled as FLAC, lossy-source rejection for lossless claims.
- SAF publication, restart recovery, duplicate downloads and MediaStore indexing.
- Playback of downloaded 16-bit/44.1 kHz and 24-bit/96 kHz FLAC on physical Android devices.

## Scope and licensing

This is a clean-room compatibility plan, not a port of Mornye's implementation. Mornye's repository declares LGPL-3.0; any source-code reuse or dependency would need a separate license and linking review. Extension packages also need their own trust, permission and source/license checks. No Mornye code has been copied into Sonora.
