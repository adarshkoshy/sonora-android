# FLAC playback and download support audit

Audit target: Android app on `fix/playback-service-provider-integration`.
Audit scope: repository source and dependency declarations currently present in this branch.

## Result

| Capability | Status | Evidence |
|---|---|---|
| Local FLAC discovery | Expected to work when Android MediaStore indexes the file | `AudioLibrary.load` queries all `MediaStore.Audio.Media` rows with `IS_MUSIC != 0`; it does not restrict to MP3/AAC. |
| Local FLAC playback | Supported by the current Media3 path on supported Android devices | Playback uses Media3 ExoPlayer and the default MediaSource/extractor stack. Media3's default extractor factory includes FLAC and Ogg FLAC extraction. |
| Navidrome FLAC playback | Possible, not yet verified end-to-end | Provider stream request asks Navidrome for `format=raw`; the Media3 provider data source feeds the response to the same player/extractor path. Actual codec, source format and server byte-range behavior still need integration testing. |
| Echo FLAC playback | Conditional on the extension returning a valid progressive FLAC candidate | Echo progressive source is handed to Media3's default extractor stack. No extension/device FLAC test has been run. |
| FLAC download/offline save | Not implemented in this Android branch | No download manager, offline file store, download queue, or SAF destination writer exists in the inspected Android sources. |
| Protected streaming downloads | Out of scope | Sonora README explicitly excludes ripping/downloading protected streaming content and bypassing provider restrictions. |

## Why local FLAC playback is expected to work

- Android app minimum SDK is 29.
- The app uses `androidx.media3:media3-exoplayer:1.5.1`.
- `PlaybackService` uses the default Media3 media-source factory for local/content URIs.
- `AudioLibrary` queries the MediaStore audio collection without an extension or MIME-type allowlist, so indexed FLAC rows are not filtered out.
- Media3's default extractor factory includes a FLAC extractor and an Ogg extractor that handles Ogg FLAC.

The Android platform documentation lists FLAC decoding on Android 3.1+ and the Media3 documentation lists FLAC as a supported progressive format. Media3 notes that its core FLAC extractor relies on a platform FLAC decoder (available from API 27); the app's minSdk 29 is above that threshold.

This is a capability assessment, not a physical-device playback test. Actual support can vary by OEM codec implementation, sample rate, bit depth, channel count and output route. Android's platform FLAC documentation describes mono/stereo and up to 48 kHz as the baseline. Some high-resolution files may require a bundled software decoder path or downsampling.

## Download design boundary

A future offline feature should be split into two explicitly different cases:

1. **User-owned/local files:** allow SAF import/copy or moving a user-selected FLAC file into an app-managed offline directory, with explicit storage permission and metadata/index refresh.
2. **User-managed Navidrome server:** optionally support an authenticated download from the user's own server only after checking its API/license/permission semantics, storing the result through SAF or app-private storage, and preserving the original FLAC bytes when the server offers them.
3. **Third-party streaming services / Echo extensions:** do not add a generic “download stream to file” path. Do not save protected/decrypted streams, DRM content, temporary stream URLs or authorization headers. Respect each provider's offline/download capabilities and terms.

For any allowed download implementation, require bounded storage, cancellation, integrity/size checks, atomic completion, retry/resume semantics where the server supports byte ranges, credential redaction, and explicit user-visible offline status.

## Recommended validation matrix

- Local FLAC: 16-bit/44.1 kHz, 24-bit/48 kHz, 24-bit/96 kHz, mono and stereo.
- Ogg FLAC and FLAC-in-Matroska where Media3 extractor supports them.
- Playback start, seek, pause/resume, headset/Bluetooth route changes, background playback.
- Navidrome: original FLAC vs server transcoding, MIME/content type, Content-Length, byte ranges/206, seek and credential handling.
- Echo: progressive FLAC candidate, request headers and redirect policy; no stream persistence.
- Record device model, Android version, decoder name, reported sample format and whether the output path is bit-perfect (do not claim bit-perfect unless verified).

## Official references

- Android supported media formats: https://developer.android.com/media/platform/supported-formats
- Media3 supported formats: https://developer.android.com/media/media3/exoplayer/supported-formats
- Media3 DefaultExtractorsFactory: https://developer.android.com/reference/androidx/media3/extractor/DefaultExtractorsFactory
