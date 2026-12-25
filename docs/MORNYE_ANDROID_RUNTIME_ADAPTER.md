# Mornye Android runtime adapter

This branch adds an Android-only adapter from Sonora's download contract to the
maintained Mornye mobile extension manager.

## Runtime ownership

- Mornye owns extension package validation/installation, manifest interpretation,
  permission grants, settings, isolated QuickJS workers, callback invocation and
  cancellation.
- Sonora owns source/quality ranking, host-generated staging directories, staged
  file validation, metadata probing, finalization and publication.
- Node.js does not execute extension JavaScript. The adapter calls the native
  Mornye manager from a blocking worker so the Android coroutine is not blocked.
- Extension packages are installed only through Mornye's package manager; this
  adapter does not unpack or execute arbitrary archives itself.

## Download contract mapping

Sonora passes the provider ID, track ID, advertised quality ID, unique request ID,
staging directory and optional prepared context. These map to Mornye's native
download request fields: extension ID, track ID, quality, item ID, output path and
prepared context.

The same unique item ID is used to cancel the Mornye download lease. Sonora then
validates the returned file path against its staging directory before accepting it.
Advertised quality labels remain sourced from each extension manifest; the
existing Sonora fallback ranking selects the next eligible provider/quality when
the requested option is unavailable.

## Licensing and distribution gate

Mornye is licensed under LGPL-3.0-only. Sonora is GPL-3.0-or-later. Before shipping
a build containing this dependency, the release must satisfy the LGPLv3 combined
work requirements, including prominent notices, copies of the GPLv3 and LGPLv3
licenses, and a user-usable way to relink/recombine the application with a
modified version of the library. The current dependency is pinned to upstream
commit a0de3896a30b6d31729a07b7ba999464bedd0ea9.

This branch is an integration prototype, not a release approval. The APK packaging
and relinking approach must be reviewed before publishing a distributable build.

## Android application integration boundary

The branch contains a dedicated UniFFI boundary in
`crates/mornye-android-bridge`, Kotlin binding configuration, an NDK build
script, Gradle wiring for generated Kotlin bindings/native libraries, and a
Kotlin `MornyeRuntimeOwner` lifecycle wrapper. The bridge exposes install,
enable, provider discovery, direct invocation, ranked download execution,
cancellation and shutdown.

`AndroidKeystoreMornyeMasterKeyProvider` generates a random 256-bit Mornye
master key and stores only its AES-GCM-encrypted form under
`noBackupFilesDir/mornye`. The wrapping key is non-exportable and held by
Android Keystore. `MornyeRuntimeOwner.create()` uses this provider by default;
tests/alternate hosts can still inject the `MornyeMasterKeyProvider` interface.

The bridge's `execute_download_json` runs Sonora's ranked provider/quality
fallback pipeline, tracks active requests, and forwards cancellation to the
runtime. It accepts a JSON selection preference using `providerId` and
`qualityId`, and returns the selected source, advertised quality label/type,
fallback reason, staged-file path and attempt count. The Android caller must
still validate/probe/finalize the staged file before publishing it.

The Kotlin wrapper exposes this as `MornyeRuntimeOwner.executeDownloadJson()`.
A caller should pass a host-created staging root and a unique item ID, retain
the item ID for `cancelDownload()`, and only publish the returned file after
the host's finalizer and audio probe succeed. For example, the preference JSON
is `{"providerId":"source.id","qualityId":"flac"}`; the quality ID must be
one advertised by an installed extension.

The native bridge is now connected to the Android application's dedicated
Mornye download service and package picker/import flow. Android CI must still
verify the exact PR head and all three native ABIs; a successful compile does not
replace fixture-package or physical-device validation.

The host must keep credentials and permission decisions in Android and must not
pass unrestricted filesystem paths or arbitrary network permissions to
extensions. Add instrumentation/fixture tests that exercise the actual
APK-to-Rust boundary before exposing extension execution or downloads in UI.


## Validation still required

- Commit the generated workspace Cargo.lock for the pinned git dependency; the current Gradle build script regenerates it before locked native builds.
- Run Rust host checks and an Android-target compile with the Android NDK and
  libclang available for rquickjs bindings.
- Add a fixture .mornye-ext package and test install, enabled-provider discovery,
  advertised quality parsing, callback invocation, cancellation and staging
  rejection on Android.
- Validate the complete Android service lifecycle with a fixture package and physical device.
- Verify the LGPLv3 packaging/relink mechanism before release.

## Native download progress bridge

Mornye's mobile runtime exposes the same progress registry used by its extension download callbacks. Sonora now exposes that registry across the UniFFI boundary:

- `download_progress_json()` returns the current `items` snapshot.
- `wait_download_progress_delta(since, timeout_ms)` blocks until a newer sequence or timeout and returns the delta (`seq`, optional `reset`, changed `items`, and `removed` IDs).
- Kotlin's `MornyeRuntimeOwner` calls both methods on `Dispatchers.IO`; the delta wait is blocking native work and must never run on the main thread.
- `MornyeProgressJson` parses snapshots and deltas into typed values, clamps untrusted progress to 0..1, and rejects invalid delta sequence values.

The Android download service owns a polling loop, maps unique request IDs to FIFO queue entries, updates notification progress and exposes cancellation. Download requests and lifecycle/history state are persisted separately in app-private SharedPreferences. The queue is reconciled against terminal history when the service is recreated, and interrupted active states are reset to QUEUED. This supports system-managed service/process recreation; it does not promise recovery after the user force-stops the app, clears app data or uninstalls it.



## Android download service and UI-facing state

The dedicated `MornyeDownloadService` is registered as a `dataSync` foreground service and is separate from the Media3 playback service. Its command boundary is `MornyeDownloadCommands.enqueue/cancel()`; UI code should call it through `MornyeDownloadViewModel` rather than starting the service directly.

The service processes requests in FIFO order and reports these lifecycle states through `MornyeDownloadStateRepository.downloads`:

- `QUEUED`, `PREPARING`, `DOWNLOADING`, `SAVING`
- terminal `COMPLETED`, `FAILED`, and `CANCELLED`
- `CANCEL_REQUESTED` while native cancellation is being acknowledged

The ViewModel exposes the repository as a `StateFlow`. The Mornye downloads screen collects it without taking ownership of the download runtime or introducing a second download state machine. Queue requests and lifecycle/history state are persisted separately; on service recreation, active states are reconciled and pending requests are restored in FIFO order.

Before MediaStore publication, the service verifies the staged file is non-empty and its canonical path remains inside the app-controlled staging directory, including canonical-path rejection of symlink escapes. Provider-controlled output names are sanitized before use as MediaStore display names. The service copies the output into `Music/Sonora` and finalizes the MediaStore pending row. A full post-download codec/metadata probe and a confirmed library-refresh handoff remain follow-up work.

Unit tests cover persisted queue serialization/order, fallback priority preservation, malformed queue records, lifecycle-state serialization/recovery, staged-file traversal and symlink rejection, empty/missing files, and safe display-name handling. Required device tests remain: Android 15+ foreground-service policy, actual extension installation and callback execution, cancellation during a real native download, FIFO behavior, progress reporting, MediaStore publication and library refresh.


## Visible Android integration

The Mornye download workflow is exposed from Settings → Mornye downloads. The screen imports extension packages using the Android document picker, displays enabled providers and their manifest-advertised quality options, and allows a provider/quality plus source track ID to be queued. The queue shows progress, cancellation, completion, provider/quality result and fallback-source use.

The remote-search-to-download handoff is not connected yet. Until a source search result supplies its extension-specific track ID, the current screen accepts that ID manually. The selected provider is placed first in the fallback ranking; other eligible installed providers follow. This is an integration-stage interface, not a claim of complete provider search or physical-device validation.

The Android CI workflow runs unit tests and Compose instrumentation on API 29 and 35, captures the Mornye screen for visual review, and checks that the built APK contains the Mornye service, UI classes, data-sync permission and all three configured native ABIs (arm64-v8a, armeabi-v7a and x86_64). The main-branch pre-release workflow repeats the release-critical checks before publishing.
