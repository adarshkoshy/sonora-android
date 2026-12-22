# Mornye extension repository compatibility

## Investigation

Mornye exposes a decentralized extension repository protocol. A user can enter either a direct HTTPS registry URL or a GitHub repository URL; the native repository layer resolves a GitHub repository to its default branch's `registry.json` on `raw.githubusercontent.com`. The registry is a JSON object with a repository-level `version`, `name`, `updated_at`, and an `extensions` array.

Registry entries include (at minimum) `id`, `name`, `version`, and may include `display_name`, `description`, `download_url`, `icon_url`, `category`, `tags`, `updated_at`, `min_app_version`, `sha256` / `checksum_sha256`, and `runtime`. Mornye accepts camelCase aliases for several fields. Its repository implementation requires HTTPS, applies bounded registry/package sizes, caches per source, and verifies a supplied SHA-256 before publishing a downloaded package.

Useful upstream references:
- https://github.com/mornyeapp/Mornye
- https://github.com/mornyeapp/Mornye/blob/main/rust_backend/crates/extensions/src/repository.rs
- https://github.com/mornyeapp/Mornye/blob/main/rust_backend/crates/extensions/src/repository/model.rs
- https://github.com/mornyeapp/Mornye/blob/main/rust_backend/crates/extensions/src/repository/package.rs
- https://github.com/mornyeapp/Mornye/blob/main/rust_backend/crates/extensions/src/manifest.rs
- https://mornye.com/docs

## Compatibility boundary

A repository catalog is not the extension runtime. Sonora currently uses a native Kotlin/Jetpack Compose Android client and Media3 playback. Mornye's extension stack is backed by a Rust extension subsystem and its own manifest, permission, storage, network, package-verification, and provider contracts. Merely downloading a Mornye package or parsing `registry.json` would not make its extensions executable in Sonora.

Do not install or execute downloaded extension code in the Android app until a compatible runtime and permission boundary exist. In particular, do not treat an arbitrary repository entry as trusted code, and do not silently grant its network, file, or storage permissions.

## Recommended phased implementation

### Phase 1 — repository discovery (safe first milestone)
- Add a dedicated Extensions / Repositories screen.
- Accept HTTPS registry URLs and GitHub repository URLs.
- Resolve GitHub default branches to `registry.json`.
- Parse and validate registry metadata with size and timeout limits.
- Show repository name, extension metadata, categories, tags, runtime, version, and checksum availability.
- Persist ordered repositories locally; support refresh and removal.
- Clearly label entries as catalog-only until runtime support ships.

### Phase 2 — package and manifest compatibility
- Implement bounded package downloads to app-private storage.
- Verify SHA-256 when supplied; reject malformed checksums and oversized packages.
- Parse and validate the Mornye extension manifest, including minimum app version, extension types, permissions, settings, and required runtime features.
- Display requested permissions before any installation confirmation.
- Keep package installation disabled until Phase 3 is complete.

### Phase 3 — execution/runtime adapter
- Decide whether Sonora will embed a compatible, maintained Rust runtime or implement a deliberately limited API-compatible runtime.
- Define a stable Kotlin-to-runtime bridge and lifecycle model.
- Enforce network-origin grants, private extension storage, file access boundaries, cancellation, resource limits, and crash isolation.
- Expose only Sonora-supported extension capabilities (initially metadata and lyrics providers); reject unsupported capabilities explicitly.
- Add conformance tests against representative upstream extensions and malformed/malicious package fixtures.

### Phase 4 — provider integration
- Add provider priority, enable/disable, per-extension settings, health checks, update pinning, and uninstall.
- Preserve local playback and the core library when extensions are unavailable or disabled.
- Keep extension repository state separate from Sonora account sync until the trust and portability model is defined.

## Suggested first supported surface

Start with repository discovery and a read-only catalog. It is useful immediately, keeps the app safe, and creates a clean seam for a future runtime adapter. Avoid claiming full Mornye extension support until a package can be safely installed, executed, permissioned, and tested end to end.

## Current status

This document records the upstream protocol investigation and implementation plan. It does not claim that Sonora can currently install or execute Mornye extensions.
