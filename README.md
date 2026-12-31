# Sonora for Android

A community Android fork of [Sonora](https://github.com/sonorahq/sonora), focused on a native listening experience with local music, online music extensions, and a multi-stack architecture.

> **Project status:** Active development. This repository is an Android-focused fork and is not an official Sonora release. Debug builds and extension integrations are experimental until their device, compatibility, and security checks are complete.

## What this fork is building

- **Local and Online source modes.** Choose whether the app should focus on music stored on the device or online sources. Local results remain available in Search; Echo catalogue search is exposed in Online mode.
- **Local music.** Browse and search device audio.
- **Echo integration.** Discover supported Echo music extensions, browse their feeds, and search where an extension exposes a search feed. Extension catalog metadata is not treated as a verified installable package.
- **Mornye integration.** Discover Mornye catalogue entries and hand catalogue results into the download flow. Provider and quality choices must come from the extension/runtime response; availability varies by extension.
- **Multi-stack foundation.** Android/Kotlin is the app layer, with shared TypeScript contracts, a React bridge, and a Node.js API workspace for cross-stack integration.

## Repository layout

| Path | Purpose |
| --- | --- |
| `android/` | Android application, Kotlin UI, playback and extension bridges |
| `packages/contracts/` | Shared TypeScript contracts and download-selection validation |
| `packages/react-bridge/` | React-facing client and provider hooks |
| `services/sonora-api/` | Node.js API service |
| `.github/workflows/` | Android, Rust and multi-stack CI workflows |

## Build the Android app

Requirements:

- Android Studio with the Android SDK
- JDK 17
- Rust toolchain and Android NDK for native components

From the repository root:

```sh
cd android
./gradlew assembleDebug
```

On Windows, use `gradlew.bat assembleDebug`.

To run Android unit tests:

```sh
cd android
./gradlew testDebugUnitTest
```

Instrumented UI tests require an emulator or connected device. CI exercises supported API levels separately; check the Actions run for the exact commit before treating a build as verified.

## Multi-stack development

Requirements: Node.js 22 or newer and npm.

From the repository root:

```sh
npm install
npm test
npm run start:api
```

The API service is a development integration surface. Configure its environment and allowed origins according to the service documentation before exposing it outside a local development environment.

## Extension and security notes

- Extension registries are discovery metadata, not proof that a package is safe.
- Mornye package installation must pass the app's validation and permission flow. Provider-specific authentication or verification may be required.
- Echo release metadata must be resolved to a concrete asset and checked for provenance, digest, package identity, archive bounds and runtime compatibility before loading. A catalog URL alone is not an install instruction.
- The currently supported Echo package set may be narrower than the complete Echo ecosystem. Do not assume every catalog entry is installable.
- Provider settings and account controls should only be surfaced when the loaded extension runtime declares and supports them.
- This project does not aim to bypass subscriptions, DRM, access controls, or service restrictions, and does not export decrypted streams or protected content.

## CI and releases

GitHub Actions is the source of truth for build and test status. A successful compile alone does not establish that UI flows, extension playback, downloads, or APK contents are correct. Before a debug APK is published, verify the relevant tests, inspect the packaged feature payload, and compare it with the previous candidate. No release should be inferred from an Actions artifact.

## Upstream

- [Sonora](https://github.com/sonorahq/sonora)
- [Echo](https://github.com/brahmkshatriya/echo)
- [Mornye](https://github.com/mornyeapp/Mornye)

This fork retains upstream project attribution and applicable licenses. See [COPYING](./COPYING) and the upstream repositories for their respective notices.
