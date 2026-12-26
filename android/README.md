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

## Custom radio stations

Open **Radio** in the bottom dock, tap **Add station**, and enter a name and the
station's direct HTTP or HTTPS audio URL. A website and an HTTPS logo URL are
optional. Prefer HTTPS. HTTP sends the address and audio without encryption.
The stream URL is saved locally, so avoid links that contain passwords or private tokens.

Tap a saved station to listen. Use the mini-player or full player to pause,
resume or move between stations. The station menu lets you copy the address,
visit the website, edit the entry or remove it. This path uses the main Media3
service and works without extensions, accounts or permission to read local audio.
Sessions is now under Settings.

Sonora follows the first stream in short PLS and M3U station listings and supports
HLS URLs ending in .m3u8. Use **Import M3U** on the Radio tab to merge an M3U or M3U8 station list. Existing
stations win when a stream URL repeats. Invalid entries are skipped. HLS manifests
belong in Add station, since they describe a single stream.

Use **Export M3U** to save all stations in order using the Android file picker.
The UTF-8 playlist uses desktop Sonora’s EXTINF names and tvg-logo attributes.
An optional EXTWEB comment preserves websites between Android imports. HTTP
logos are preserved in the playlist but only HTTPS logos are displayed. Export
includes complete stream URLs, including any query parameters.
The station list is stored in app-private storage outside Android backups and
survives restarts and compatible updates. Uninstalling or clearing app data removes it.

The opt-in tests below save two NOAA weather stations through the UI on a disposable
emulator and verify playback across process restarts. They require the two public
streams to be available.

```sh
adb shell am instrument -w -e radioLive true -e class org.sonora.android.RadioTest#saveWeatherStations org.sonora.android.test/androidx.test.runner.AndroidJUnitRunner
adb shell am force-stop org.sonora.android
adb shell am instrument -w -e radioLive true -e class org.sonora.android.RadioTest#playSavedWeatherStations org.sonora.android.test/androidx.test.runner.AndroidJUnitRunner
```

## Android extensions and playback

Home and Settings both open the extension screens. The floating five-tab dock and
mini-player use the Android 12+ system palette with a neutral fallback on Android
10 and 11. Swipe the mini-player left or right to skip tracks. Tap the artwork or
track title for the full player.

- **Mornye** imports trusted download-provider packages using the system document
  picker. Select the provider and one of its advertised qualities, then enter its
  source track ID. Format availability depends on the provider. This screen does
  not provide Mornye metadata search or lyrics.
- **Echo** runs inside Sonora using Echo Common 1.0. Tap **Echo** on Home,
  choose **Install**, then open the installed provider to browse or search.
  You can also pick a matching release with **Import .eapk file**. No separate
  Echo installation or Android package installer is required.

  The supported releases are [Radio Browser v41b125b](https://github.com/m-tki/echo-radiobrowser-extension/releases/tag/v41b125b)
  and [TuneIn v1dfc47c](https://github.com/m-tki/echo-tunein-extension/releases/tag/v1dfc47c).
  Sonora checks each package against its pinned SHA-256 before saving and loading it.
  New versions require their own compatibility review and digest. The private
  Media3 service runs in a separate process with Sonora's UID and permissions.
  Never treat it as a sandbox for arbitrary plugins.

  Playback resolves one selected radio station at a time. Only compatible HTTPS
  audio sources are accepted. Cleartext, nonstandard ports, redirects, encrypted
  streams and some regional feeds can be unavailable. Removing a package deletes
  its executable file and retains its preferences.

### Real extension tests

On a disposable emulator, install both debug APKs. Copy the two release files
into the target app's external files directory as shown below. These opt-in
checks access the network and briefly play spoken weather broadcasts. They
require the upstream stations to be online and available in your region.

```sh
adb shell mkdir -p /sdcard/Android/data/org.sonora.android/files
adb push radio_browser-41b125b.eapk /sdcard/Android/data/org.sonora.android/files/radio_browser.eapk
adb push tunein-1dfc47c.eapk /sdcard/Android/data/org.sonora.android/files/tunein.eapk
adb shell am instrument -w -e echoLive true -e weather true -e class org.sonora.android.EchoReleaseTest org.sonora.android.test/androidx.test.runner.AndroidJUnitRunner
```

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
