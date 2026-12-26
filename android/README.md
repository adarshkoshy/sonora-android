# Sonora Android

Native Android companion application for Sonora. This project lives alongside the existing Rust/GPUI desktop application; it does not replace or modify desktop sources.

## Features

- Kotlin Android app built with Jetpack Compose and a dark Sonora-inspired interface
- Home, search, local library, favourites and playlists screens
- Device-local audio discovery through Android MediaStore, including mounted external volumes
- Automatic library refresh when MediaStore reports audio additions, removals, or metadata changes
- Album and artist browsing with artwork and track counts
- Local album artwork loading
- Media3 ExoPlayer with a MediaSession background playback service
- Audio focus and audio-becoming-noisy handling
- Background playback with previous/next controls and a synchronized mini-player
- Full-screen now-playing view with seek controls, elapsed/total time and artwork
- Shuffle and repeat modes (off, repeat one and repeat all)
- Playback queue viewer with current-track indication, direct track selection, per-track removal, move-up/move-down reordering and clear-queue confirmation
- Locally persisted favourites and playlists
- Playlist creation, playback, adding tracks and deletion with a deletion confirmation

## Android extensions and playback

Home and Settings both open the extension screens. The floating five-tab dock and
mini-player use the Android 12+ system palette with a neutral fallback on Android
10 and 11. Swipe the mini-player left or right to skip tracks. Tap the artwork or
track title for the full player.

- **Mornye** imports trusted download-provider packages using the system document
  picker. Select the provider and one of its advertised qualities, then enter its
  source track ID. Format availability depends on the provider. This screen does
  not provide Mornye metadata search or lyrics.
- **Echo** connects to the legacy Android Echo or Echo Nightly MediaLibraryService.
  Install and configure music extensions in Echo. Open Echo in Sonora, select an
  extension and browse its home, library or search folders. The first page of each
  folder is supported. Echo resolves the selected queue and plays it through its own
  session. Sonora controls that session until a local track is selected. Sonora
  does not load Echo APKs into its process. The Compose Multiplatform rewrite is
  outside this integration.

## Build

Open the `android/` directory in Android Studio with JDK 17 and Android SDK 35. Sync Gradle and run the app on Android 10 or newer.

The native bridge task also needs Bash, Rust with rustup, Clang, CMake and
Android NDK 27.2.12479018. Set ANDROID_NDK_HOME to the NDK directory. The
[Android workflow](../.github/workflows/android.yml) documents the Linux setup.

With Gradle 8.9 and Android SDK 35 installed, run

```sh
cd android
gradle assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions runs the Android debug build for changes under `android/` and uploads the APK as a workflow artifact when successful. See [Android build workflow](../.github/workflows/android.yml) and the repository's [Actions runs](https://github.com/adarshkoshy/sonora-android/actions).

## Development roadmap

- Verify queue management and playback restoration through physical-device testing
- Add playlist rename and additional library-management operations
- Consider drag-and-drop queue reordering as a future usability enhancement (move-up/move-down is available now)
- Continue testing notification and lock-screen controls across Android versions and OEM battery policies
- Configure a signed production release once release-keystore credentials are supplied securely
- Add provider integrations only through supported official APIs and account terms; no stream ripping, DRM bypass, or protected-content downloads

## License

This work is part of the Sonora fork and is distributed under GPL-3.0-or-later, consistent with the upstream repository license.
