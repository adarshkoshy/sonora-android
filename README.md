# Sonora Android

**An Android-focused fork of [Sonora](https://github.com/sonorahq/sonora), combining a native Kotlin app with Rust extension infrastructure and a JavaScript integration workspace.**

[![GitHub Actions](https://img.shields.io/badge/GitHub-Actions-2088FF?logo=githubactions&logoColor=white)](https://github.com/adarshkoshy/sonora-android/actions)
[![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](./COPYING)

> **Development status:** Active development. This is an experimental Android fork, not an official upstream Sonora release. Some provider and extension flows still require live-device compatibility testing. Check CI and the release page before installing a build.

## Overview

Sonora Android aims to bring the Sonora music experience to Android with a mobile-first interface, provider and extension discovery, playback integration and a maintainable multi-stack architecture.

This repository is based on the open-source [Sonora](https://github.com/sonorahq/sonora) codebase, but focuses on the Android application and its supporting integration layers.

### Project goals

- Build a dedicated Android experience using native Android technologies.
- Provide coherent Library, Search, Repository, Settings, Queue and Now Playing experiences.
- Integrate provider ecosystems with explicit metadata, permission and package-validation boundaries.
- Support shared provider/download contracts across Android-facing code, React and Node.js.
- Verify changes with automated tests and inspection of the packaged APK—not merely a successful compile.

## Features and implementation status

The following implementation areas are present in the codebase. Their presence in source code does not guarantee that every provider or extension has passed end-to-end testing.

### Android application

- Kotlin and Jetpack Compose UI with Material 3.
- AndroidX Media3 playback and media-session dependencies.
- Library, Search, Repository, Settings, Queue and Now Playing surfaces.
- Mornye downloads and provider-selection UI.
- Native Mornye bridge libraries for `arm64-v8a`, `armeabi-v7a` and `x86_64`.
- Instrumentation fixtures for exercising provider and download UI states.

### Mornye

The Android app integrates the Mornye runtime through a Rust/UniFFI bridge. Integration work includes extension registry parsing, runtime/provider operations, permission-aware access and download-related UI/service flows.

Mornye registry entries may include a display name, version, category, tags, minimum app version, HTTPS package URL and SHA-256 digest. Registry metadata is not itself a security guarantee: package validation and the existing permission-reviewed installation flow remain important.

Live behavior depends on the extension, its permissions, upstream provider APIs and the device. Test individual extensions before treating them as fully supported.

### Echo

The project includes Echo catalog discovery and handling for Echo extension metadata and packages. An Echo catalog can provide release metadata rather than a direct installable package. Discovery does not prove that a compatible Android asset has been resolved or verified.

Installation must account for release-asset selection, provenance and integrity, package/manifest validation and runtime compatibility. Not every catalog entry is necessarily installable on Android.

## Architecture

| Layer | Technology | Responsibility |
| --- | --- | --- |
| Android app | Kotlin, Jetpack Compose, Material 3 | Mobile UI, navigation, lifecycle and playback integration |
| Playback | AndroidX Media3 | Android media playback and media-session components |
| Native extension bridge | Rust, UniFFI, Mornye | Native runtime and Android-facing extension bridge |
| Shared contracts | JavaScript ES modules | Provider and download-selection contracts |
| React bridge | React, JavaScript | React client and provider hooks |
| API service | Node.js | Provider and download-resolution HTTP endpoints |

The React/Node workspace is an integration foundation. It is not a requirement for the Android app to run a local Node.js server.

## Provider and extension compatibility

Providers can differ in authentication, metadata, playback, lyrics, quality options and download-source availability.

- A catalog listing does not guarantee sign-in, playback, metadata retrieval or downloads.
- Extensions may require credentials, OAuth or provider-specific permissions.
- Third-party extensions can change independently of Sonora Android.
- Do not install a package solely because a repository lists it.
- When reporting a problem, include the extension/repository, app commit or build, device and Android version. Never include passwords, tokens or session cookies.

### Download quality and fallback

The shared selection logic is designed to select a requested quality when the selected provider advertises it. If the requested option is unavailable, it can fall back to the next suitable advertised source.

Quality labels should reflect the format or quality reported by the selected source. Availability varies by provider, and provider metadata may be incomplete or inaccurate. The app should not promise a format that the selected source does not advertise.

Use download functionality only where provider terms and content rights permit it. This project is not intended to bypass DRM, subscriptions or service restrictions.

## Build the Android app

### Requirements

- JDK 17.
- Android SDK and build tools for compile SDK 35.
- Android NDK **27.2.12479018**.
- Rust toolchain, Cargo and rustup.
- Rust Android targets: `aarch64-linux-android`, `armv7-linux-androideabi` and `x86_64-linux-android`.
- Native build tools required by Rust dependencies, including a C/C++ toolchain and CMake.

Set the NDK location before building:

```sh
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/27.2.12479018"
```

### Build a debug APK

From the repository root:

```sh
cd android
gradle assembleDebug
```

Output:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

The Android Gradle build invokes the Mornye bridge build script and stages generated Kotlin bindings and native libraries in the Android app build directory.

To build the bridge manually from the repository root:

```sh
bash scripts/build_mornye_android_bridge.sh
```

The script requires `ANDROID_NDK_HOME` and the Android Rust targets listed above.

## Tests and APK verification

Run Android JVM unit tests:

```sh
cd android
gradle testDebugUnitTest
```

Run instrumentation tests on an attached device or emulator:

```sh
gradle connectedDebugAndroidTest
```

After building, verify the expected native and app payload:

```sh
bash scripts/verify_sonora_android_apk.sh android/app/build/outputs/apk/debug/app-debug.apk
```

The verification script checks for the Mornye native libraries, expected app components, download service and relevant manifest declarations. Passing this check confirms those items are packaged; it does not prove every extension works against a live provider.

## Node.js and React workspace

The root npm workspace contains:

- `packages/contracts`: shared provider and download-selection contracts.
- `packages/react-bridge`: React-facing client and provider hooks.
- `services/sonora-api`: Node.js API service.

Requirements: Node.js 22 or newer and npm.

Install dependencies and run API tests from the repository root:

```sh
npm install
npm test
```

Start the API service:

```sh
npm run start:api
```

The API service includes health, provider-catalog and download-resolution endpoints. Shared contracts validate provider and quality-selection data, including fallback when a requested option is not advertised by the selected source. The React bridge is a workspace package and is not currently a separately published npm package.

## Rust workspace

Rust code is managed by the root Cargo workspace. Common checks:

```sh
cargo test --workspace
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
```

Some crates require platform-specific system libraries and native build dependencies. Android bridge builds additionally require the Android NDK and Android Rust targets.

## CI, APK artifacts and releases

GitHub Actions workflows cover Android, Rust and the Node.js multi-stack workspace. See the [Actions page](https://github.com/adarshkoshy/sonora-android/actions) for current results.

An APK uploaded to an Actions run is a workflow artifact; it is not automatically a GitHub Release. This repository also contains a workflow for publishing a verified Android debug pre-release. That workflow is configured to publish from the `main` branch after its build, test and APK-verification steps complete.

A successful compile or an uploaded artifact alone is not release approval. Before publication, verify the relevant Android tests and inspect the packaged APK to confirm the requested features are present.

- [Actions and artifacts](https://github.com/adarshkoshy/sonora-android/actions)
- [Pull requests](https://github.com/adarshkoshy/sonora-android/pulls)
- [GitHub releases](https://github.com/adarshkoshy/sonora-android/releases)

## Security and responsible use

Sonora Android is not a piracy tool.

- Do not use it to circumvent DRM, subscriptions, authentication or provider restrictions.
- Do not extract or distribute decrypted streams, DRM licences or content keys.
- Treat extension packages as third-party code. Review their source, permissions and provenance.
- Treat credentials, OAuth tokens and session cookies as sensitive.
- Report suspected vulnerabilities privately to the maintainer rather than publishing exploit details.

Third-party providers and extensions remain subject to their own terms, policies and content rights.

## Repository layout

```text
.
├── android/                  # Kotlin Android application
├── crates/                   # Rust workspace crates and Mornye bridge
├── packages/
│   ├── contracts/            # Shared provider/download contracts
│   └── react-bridge/         # React client and hooks
├── services/
│   └── sonora-api/           # Node.js API service
├── scripts/                  # Native bridge build and APK verification
├── .github/workflows/        # CI and pre-release workflows
├── Cargo.toml                # Rust workspace
└── package.json              # npm workspaces and root scripts
```

## Contributing

Bug reports and focused contributions are welcome.

1. Check existing issues and pull requests for duplicates.
2. Include reproducible steps, app commit/build, device and Android version.
3. Include relevant logs with credentials and personal data removed.
4. For UI changes, add screenshots or a short recording where practical.
5. For provider/extension changes, add tests for parsing, validation and failure cases.
6. State which layer is affected: Android, Rust, shared JavaScript contracts, React bridge or Node.js service.

Keep changes scoped and document provider-specific assumptions or compatibility limitations.

## Upstream project and acknowledgements

This repository is based on the open-source [Sonora project](https://github.com/sonorahq/sonora). The upstream project and its contributors retain their original attribution. This is an Android-focused fork and is not the official upstream Sonora distribution.

Related projects and technologies:

- [Sonora upstream](https://github.com/sonorahq/sonora)
- [Mornye](https://github.com/mornyeapp/Mornye)
- [Echo](https://github.com/brahmkshatriya/echo)
- [Jetpack Compose](https://developer.android.com/compose)
- [AndroidX Media3](https://developer.android.com/media/media3)
- [Rust](https://www.rust-lang.org/)
- [UniFFI](https://mozilla.github.io/uniffi-rs/)
- [React](https://react.dev/)
- [Node.js](https://nodejs.org/)

See the upstream repository and dependency licence files for complete attribution and licensing information.

## License

This project is distributed under the GNU General Public License, version 3 or (at your option) any later version. See [COPYING](./COPYING).

Upstream Sonora code and third-party dependencies retain their respective copyright notices and licences. This README does not replace those notices or the licence terms shipped with the repository.
