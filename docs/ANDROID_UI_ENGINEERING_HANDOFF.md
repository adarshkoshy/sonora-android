# Android UI engineering handoff

**Audience:** Sonora Android design/UI contributor  
**Purpose:** Give the UI implementation concrete engineering capabilities, integration boundaries, and acceptance cases. This document does not prescribe visual styling. The active visual direction remains the current Sonora UI/design PR and its approved design specification.

## Ownership boundaries

- Compose owns presentation, navigation, accessibility, and user interaction.
- The Android playback service and Media3 MediaController remain the single source of truth for playback, queue, session commands, and timer execution.
- Provider repositories/ViewModels own account and catalogue state. UI must render their state rather than duplicate network/account state locally.
- Rust owns native extension execution and download orchestration. Node.js exposes authenticated metadata/selection APIs; it must not execute Mornye or Echo extension code.
- Do not change playback, provider, storage, or Rust implementation files as part of a UI-only change. If a required contract is absent on the UI branch, document the dependency rather than inventing a fake action.

## UI work to prepare

### 1. Navigation and Settings correctness
- Keep the Settings destination distinct from Library. Verify every bottom-navigation item and Settings entry navigates to its own route.
- Settings rows must open the corresponding destination/action, not silently route to Library.
- Preserve navigation state when moving between Home, Search, Library, Now Playing, Queue, and Settings.
- Include empty, loading, error, permission-denied, and populated states wherever the underlying feature exposes them.
- Add UI tests for destination selection and Settings navigation regressions.

### 2. Playback surfaces
- Home, Library, Search, Now Playing, mini-player, and Queue must observe the existing Media3 controller/session state.
- Controls must issue MediaController commands; do not introduce a Compose-owned playback state machine.
- Reflect buffering, playing/paused, ended, and playback error states from the controller.
- Queue actions must use the service-owned queue and preserve ordering, current item, shuffle, and repeat state.
- Keep artwork/content surfaces readable; glass treatment belongs to navigation/chrome/dialog surfaces according to the approved design spec.

### 3. Sleep timer affordance
The engineering integration candidate exposes a service-owned command contract:
- Start action: `org.sonora.android.SLEEP_TIMER_START`
- Cancel action: `org.sonora.android.SLEEP_TIMER_CANCEL`
- Duration extra: `duration_ms`
- Start with `MediaController.sendCustomCommand(SessionCommand(START, Bundle.EMPTY), Bundle().apply { putLong(KEY_DURATION_MS, minutes * 60_000L) })`.
- Cancel with `sendCustomCommand(SessionCommand(CANCEL, Bundle.EMPTY), Bundle.EMPTY)`.
- Supported UI presets on the integration candidate: 15, 30, 45, and 60 minutes.

**Important integration caveat:** these commands currently provide start/cancel only. There is no confirmed timer-state/remaining-time query or event contract in the UI branch. Until a state contract is integrated, the UI may offer start/cancel but must not display a fabricated active countdown or claim an active timer after process recreation. The timer service, not Compose, owns expiry and persistence.

### 4. Provider account/settings surfaces
The engineering work includes a multi-account Navidrome/OpenSubsonic repository and account ViewModel on separate engineering PRs. The design branch does not automatically contain those changes yet.

Prepare a provider-management screen/state design that can later bind to the real ViewModel:
- Account list with per-account connection/verification status.
- Add/connect flow, server URL and credential input, authenticated connection result.
- Refresh and disconnect actions.
- Per-account loading/error state and partial failure when one server is unavailable.
- Never display or log API keys; credentials remain in the Android Keystore-backed store.
- Search results may later combine local MediaStore and remote provider hits, with source/account attribution and provider-specific failure state.

Do not wire pretend account persistence or direct API calls in Compose. Integrate only after the corresponding ViewModel/repository contract is brought onto the integration branch.

### 5. Extension/download quality surfaces
Mornye compatibility work is being implemented in the Rust/native layer. The UI should be designed to consume provider metadata, not execute extension code.

Required presentation states:
- Installed extension list with enabled/disabled and runtime/load status.
- Download providers separated from metadata-only extensions.
- Quality choices must be derived from each provider's advertised qualityOptions, showing source/provider and advertised audio type.
- If the selected type is unavailable, the download resolver may choose the next eligible provider/quality. Show the selected/fallback source and the reason; do not silently imply the original source was used.
- Show preparing, downloading, finalizing, completed, failed, and cancelled states from host-owned job state.
- Provide retry/cancel only where the backend contract supports them.
- Do not infer actual codec solely from a filename suffix. Keep source-advertised format and any measured file metadata distinct.

The native Mornye adapter is still a prototype pending Android-target compilation, runtime fixture tests, service wiring, and license/packaging review. Do not expose a working install/run/download UI until those gates pass.

### 6. Echo online sources
Echo integration is a separate provider path from Mornye. Engineering has a validated-source model and Media3 source factory foundation for progressive, HLS, and DASH streams, but extension APK installation/execution and end-to-end online discovery/playback are not yet available. UI may reserve a provider/source presentation pattern, but must not advertise generic Echo extension installation or working online playback until the runtime and discovery path are integrated and tested.

### 7. Playlist and lyrics integration
The engineering integration candidate includes local synced LRC lyrics and playlist/M3U foundations on separate branches. When integrating:
- Lyrics selection uses the system document picker and persists only user-granted document access.
- Show missing/unavailable lyric states; sync follows Media3 playback position.
- Playlist import/export must communicate skipped, ambiguous, and unsupported entries. Current local M3U resolution is MediaStore-backed; do not imply arbitrary filesystem or remote playlist support.
- Keep import/export errors recoverable and avoid mutating a playlist on failed imports.

## Acceptance checklist for the UI PR

- [ ] Settings opens Settings, never Library; all navigation destinations are independently reachable.
- [ ] Home, Search, Library, Now Playing, Queue, and Settings have loading/empty/error/populated states appropriate to available data.
- [ ] Playback controls and queue are controller/service-backed; no duplicate playback state.
- [ ] Sleep timer uses the service command contract only when that contract is present on the integration branch; no fabricated countdown.
- [ ] Provider UI renders ViewModel state and never handles/stores raw credentials.
- [ ] Download quality labels identify provider/source and advertised type; fallback is explicit.
- [ ] Extension installation/execution and Echo online playback are not presented as available before their runtime gates pass.
- [ ] Lyrics and playlist UI reflects actual SAF/MediaStore limitations.
- [ ] UI tests cover navigation, Settings routing, and key empty/error states.
- [ ] Visual QA includes Home, Library, Now Playing, Queue, and a dialog on API 29 and API 35+, with device/emulator details and screenshots; verify modal/cross-window blur and wallpaper-derived accent behavior.

## Branching / integration note

This handoff is documentation-only and is intended to be read alongside the current UI PR. Engineering contracts described as being on separate PRs are dependencies, not a claim that those implementations are already present on the UI branch. Keep UI changes on the UI branch and engineering changes on their respective branches until an explicit integration candidate is created.
