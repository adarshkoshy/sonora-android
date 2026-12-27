# Mornye extension runtime compatibility

## Status

This document defines the implementation boundary for native Mornye extension support in Sonora. It is an integration specification, not a claim that extensions can already be installed or executed. The current `music::mornye_download` module is a provider/download contract only; a concrete runtime adapter is still required.

## Runtime placement

Mornye extensions must execute in the Rust/native layer. The Mornye reference implementation hosts JavaScript with QuickJS through `rquickjs`, creates an isolated VM for an extension worker, and applies memory, stack and interrupt/deadline controls. The Node.js API is not an extension runtime and must not evaluate extension source.

The preferred integration is to consume a compatible Mornye runtime implementation or a narrowly scoped upstream crate if its public API, target support, dependency graph and LGPL-3.0-only terms are compatible with this GPL-3.0-or-later repository. Do not copy Mornye implementation files into Sonora without a separate license review and attribution. Do not introduce a second, partial QuickJS host that claims compatibility while omitting Mornye's prelude and host bindings.

## Manifest compatibility

The extension catalogue must parse the Mornye manifest rather than inventing a Sonora-only manifest format. At minimum retain:

- `name`, `displayName`, `version`, `description`, `type`
- `permissions.network`, `permissions.storage`, `permissions.file`, `permissions.allowHttp`
- `settings` including secret, required, default, options and action fields
- `qualityOptions` including stable `id`, `kind`, `label`, `description` and quality-specific settings
- `capabilities` and any declared download/session capabilities used by the runtime

Only extensions declaring `download_provider` may appear as download sources. Metadata-only providers must not be offered as download sources. Keep the full manifest available to the runtime; the existing `DownloadProviderManifest` is intentionally only a subset for ranking and UI selection.

Quality IDs are opaque and must match manifest-advertised IDs. Use the provider's label and kind when displaying an option. Do not synthesize a FLAC option from a text label or guess a quality ID. If a requested option is missing, use the existing ranked fallback algorithm: exact option from another provider, same advertised audio kind where available, then the next advertised option in provider priority order. Explain the actual source and advertised type selected.

## Download invocation contract

The reference Mornye download manager invokes a provider callback with positional arguments equivalent to:

1. Track ID
2. Advertised quality ID
3. Host-generated output/staging path
4. Options object containing `resolutionTimeoutMs` and optional `preparedContext`

Mornye correlates progress and cancellation with a unique item/request ID held by the runtime control object. The host exposes download lifecycle status to the extension (preparing/downloading/finalizing); provider code does not get authority to mark a file complete.

Sonora's `ProviderDownloadRequest::invocation` already models these arguments. Preserve that contract when adapting to the real runtime. The request ID must be unique, validated and used for all progress/cancel events.

## Worker and host responsibilities

The concrete adapter must:

- Load and initialize each extension in an isolated worker/VM, not in the Android UI thread.
- Apply bounded memory, stack and execution time limits; interrupt execution on cancellation or timeout.
- Expose only permission-granted host services. Network origins must be checked against the extension's declared/granted permissions; file access must be restricted to the host staging area and explicitly granted capabilities.
- Keep extension settings and credentials in the native credential store; never send secrets to the React client or log them.
- Reuse a worker only when its extension identity, manifest generation and settings generation still match. Tear it down on disable, uninstall, permission changes, settings changes or unhealthy execution.
- Route progress through host-owned state transitions and reject malformed, stale or out-of-order events.
- On cancellation, stop the active worker operation, wait only a bounded time for cooperative cleanup, then tear down the worker if it does not stop.
- Validate the callback result as untrusted data. Resolve the returned file only if it is a regular file contained within the host-created staging directory; reject traversal and symlink escapes.
- Keep final naming, metadata probing, container conversion and publication in the native host. An extension result is never itself proof of completion.

## Audio format and fallback semantics

The picker is based on each source's advertised `qualityOptions`. Labels should identify the source and the source's declared audio type. When a selected type is unavailable, Sonora should automatically move to the next eligible source/option and report that fallback.

Provider-declared quality is descriptive metadata, not a measured codec probe. Preserve the provider's advertised label/type in the download record, and separately store measured codec/container/bit depth/sample rate when the host can probe the resulting file. Do not silently relabel a provider's output based solely on a filename extension.

## React and Node boundary

React consumes typed provider catalogue and download-state data. Node.js may authenticate requests, expose provider metadata and coordinate app/service operations, but it must not execute extension JavaScript or own the final downloaded file. Native Rust/Kotlin remains authoritative for extension execution, cancellation, filesystem staging, codec probing and finalization.

The existing Android-to-Node transport client is only a transport foundation; it is not yet connected to a running service or native extension manager. Do not mark the multi-stack bridge complete until end-to-end tests prove the native provider catalogue can be read and download requests reach the native worker.

## Required test gates

Before enabling Mornye extensions in a user-facing build, add tests for:

- Real Mornye manifest fixtures, including optional/null fields, quality-specific settings and permission declarations.
- Rejecting malformed manifests, duplicate quality IDs and non-download providers.
- Loading a fixture extension and invoking its download callback through the real runtime/prelude.
- Worker isolation: extension globals from one provider cannot leak into another provider.
- Memory/stack/deadline enforcement and worker teardown after timeout.
- Permission-denied network/file/storage operations.
- Progress correlation, duplicate/stale event rejection and cancellation during active execution.
- Rejecting output outside staging, symlink escapes, missing files and non-regular files.
- Source/quality fallback when a preferred option or provider fails.
- Host-side codec/container probing and finalization independent of extension-reported metadata.

No UI work is included in this branch. The design AI's UI branch must remain independent.
