# Sonora API client integration

Android and React use the same /api/v1 account and device endpoints.

## Android
- SonoraApiClient provides registration, login, account lookup, device registration/list/revocation, and logout.
- Bearer tokens are encrypted with AES-GCM using an Android Keystore key.
- Configure the API origin with Gradle property SONORA_API_BASE_URL, e.g. -PSONORA_API_BASE_URL=https://api.example.com.
- For Android emulator local development use -PSONORA_API_BASE_URL=http://10.0.2.2:3000. Production must use HTTPS.
- The client is a service foundation and does not redesign or replace Compose screens.

## React
- web/src/api.ts exposes typed account and device calls.
- The 30-day bearer token is memory-only. Reload intentionally ends the session rather than persisting a long-lived token in localStorage or sessionStorage.
- Persistent browser sessions should wait for short-lived access tokens plus refresh-token rotation in a secure httpOnly cookie.

## Follow-up
- Wire the client methods into the existing account/settings UI without changing its visual design.
- Add end-to-end tests against a deployed HTTPS API.
- Android local playback remains independent of account/API availability.


## UI integration points (no visual changes included)

- Android: `MainActivity` provides `SonoraAccountViewModel` to `SonoraApp`. Existing Compose account/settings destinations can observe `accountViewModel.state.collectAsState()` and call `signIn`, `register`, `refreshAccount`, `refreshDevices`, `registerCurrentDevice`, `revokeDevice`, and `signOut`. The ViewModel restores an existing encrypted session on app launch.
- React: `SonoraAuthProvider` is mounted in `main.tsx`. Existing screens can call `useSonoraAuth()` for user, device list, loading/error state, and login/register/logout/device actions.
- No new account/settings screen or visual styling is introduced by this engineering change. The existing UI workstream retains ownership of screen layout and presentation.

## Android build configuration

Set the Gradle property `SONORA_API_BASE_URL` to the HTTPS origin of the account service. Sonora appends `/api/v1`. Without an origin the account control stays hidden and offline playback stays available. The web companion uses `VITE_SONORA_API_URL`.
