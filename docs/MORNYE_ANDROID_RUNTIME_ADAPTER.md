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

## Validation still required

- Regenerate and commit the workspace Cargo.lock for the pinned git dependency.
- Run Rust host checks and an Android-target compile with the Android NDK and
  libclang available for rquickjs bindings.
- Add a fixture .mornye-ext package and test install, enabled-provider discovery,
  advertised quality parsing, callback invocation, cancellation and staging
  rejection on Android.
- Wire the adapter into the Android download service and lifecycle owner.
- Verify the LGPLv3 packaging/relink mechanism before release.
