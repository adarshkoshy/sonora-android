# Sonora Android

Native Android companion application for Sonora. This project lives alongside the existing Rust/GPUI desktop application; it does not replace or modify desktop sources.

## Implemented

- Kotlin Android app with Jetpack Compose and a dark Sonora-inspired interface
- Home, search, local library, favourites and playlists screens
- Device-local audio discovery through Android MediaStore
- Local album artwork loading
- Media3 ExoPlayer with a MediaSession background playback service
- Audio focus and audio-becoming-noisy handling
- Queue playback with previous/next controls
- Compact mini-player and full-screen now-playing view
- Seek controls and elapsed/total time
- Locally persisted favourites and playlists

## Build

Open the `android/` directory in Android Studio with JDK 17 and Android SDK 35. Sync Gradle and run the app on Android 10 or newer.

From a machine with Gradle 8.9 and Android SDK 35 installed:

```sh
cd android
gradle assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions also runs the Android debug build for changes under `android/` and uploads the APK as a workflow artifact when successful.

## Next steps

- Resolve any issues found by the first CI build
- Add playlist rename/delete and queue editing
- Add album and artist browsing
- Improve notification and lock-screen controls
- Add provider integrations only through supported official APIs and account terms
- Test on physical Android devices and release signing

## License

This work is part of the Sonora fork and is distributed under GPL-3.0-or-later, consistent with the upstream repository license.
