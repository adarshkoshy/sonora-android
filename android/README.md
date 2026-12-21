# Sonora Android

Native Android companion application for Sonora. This project lives alongside the existing Rust/GPUI desktop application; it does not replace or modify desktop sources.

## Implemented in the current scaffold

- Kotlin Android application with Jetpack Compose
- Dark Sonora-inspired home, search, library and favourites screens
- Device-local audio discovery through MediaStore
- Media3 ExoPlayer and MediaSession service
- Queue playback with previous/next controls
- Mini-player with play/pause and seek slider
- Favourites persisted locally with SharedPreferences
- GitHub Actions workflow to assemble a debug APK

## Build

Open the `android/` directory in Android Studio with JDK 17 and Android SDK 35. Sync Gradle and run the app on Android 10 or newer.

From a machine with Gradle 8.9 and Android SDK 35 installed:

```sh
cd android
gradle assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.

## Known next steps

- Verify the first CI build and fix any SDK/dependency issues it reports
- Add album artwork and a full now-playing screen
- Improve queue editing and playlist management
- Add persistent library refresh and sorting
- Implement streaming-provider connections only through supported official APIs and account terms

## License

This work is part of the Sonora fork and is distributed under GPL-3.0-or-later, consistent with the upstream repository license.
