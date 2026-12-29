# Extension catalog and package compatibility

This document records the package contracts used by Sonora's Mornye and Echo catalog adapters. Catalog metadata is discovery data; it is not itself a trusted executable package.

## Mornye

- The Mornye registry is a JSON object containing an `extensions` array.
- Registry package entries advertise a `.sflx` download URL and SHA-256 digest. Sonora must require HTTPS, validate the digest format, verify the downloaded bytes against the digest, and keep the native Mornye installer as the package validation boundary.
- Minimum app compatibility is enforced by the Mornye package manifest field `minAppVersion`. The upstream native runtime's `ExtensionEnvironment::validate_gates` compares that manifest value with the app version supplied to `ExtensionManager::new` before the runtime is created.
- The registry's `min_app_version` field is useful catalogue metadata, but it must not replace the package-manifest gate. Do not invent a second comparison against Sonora's marketing version string.

## Echo

- The Echo all-in-one catalogue is a top-level JSON array. Its `updateUrl` values point to release metadata endpoints, commonly GitHub's `/releases/latest` API; they are not package download URLs.
- Resolve release metadata separately. A candidate asset must be an explicitly published `.eapk` or supported `.apk` asset. Ignore source archives, arbitrary binaries, and assets with ambiguous names.
- Record the release tag, asset filename, asset URL, byte size, and any publisher-provided digest (for example GitHub's `sha256:<hex>` asset digest). Do not treat a missing digest as verified.
- Before installation, enforce HTTPS and redirect policy, bounded download size, exact digest verification where available, archive entry/path and decompression limits, expected Echo package structure, manifest identity, and permission review. Any missing or failed check leaves the entry as metadata-only and non-installable.
- Keep Echo's package/runtime adapter separate from Mornye's `.sflx` installer. An Echo `.eapk` is not a Mornye package.

## Current implementation boundary

The current catalog parser reads both catalogue shapes. Echo entries remain release-metadata-only, except for the existing explicitly pinned Echo packages. Do not expose a generic Install action for all Echo catalogue entries until the release resolver and package-verification pipeline above are implemented and tested.