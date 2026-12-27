# Navidrome catalog search contract

This note describes the provider-facing contract introduced by
`NavidromeCatalogSearchRepository`.

## Scope

- Searches all currently connected Navidrome/OpenSubsonic accounts concurrently.
- Returns account-qualified hits and per-account success/error status so the UI can
  display partial results without treating one server failure as a global failure.
- Keeps local MediaStore search outside this repository; the presentation layer can
  combine local and provider results without coupling provider code to Compose.
- Uses an opaque `sonora-provider` playback URI. The Media3 data-source bridge resolves
  the API key from Android Keystore-backed storage only when the stream is opened.
- Namespaces Media3 item IDs by account using a length-prefixed account identifier to
  avoid collisions when two servers use the same Subsonic song ID.

## UI integration

The Search screen can call `search(query)` from a lifecycle-aware ViewModel and render:

- `hits`: remote songs, with `accountName` as the source label;
- `sources`: per-server result count and failure state;
- an empty `sources` list: no connected Navidrome accounts, not “zero matches”.

Do not show a provider as connected based on a static logo or configuration draft.
Only accounts returned by `NavidromeProviderRepository.connectedAccounts()` are
considered connected (metadata and decryptable secret both present).

## Limits and remaining work

- Query length is capped at 200 characters; each provider returns at most 100 songs.
- This contract does not add a Compose screen or connection form.
- Provider API failures and unexpected account-local exceptions are reported per account; coroutine cancellation still propagates. No cross-provider ranking is applied.
- A UI-facing ViewModel and connection flow still need to be implemented.
- Remote stream playback still requires real-server and device validation, including
  range/seek behavior, server transcoding and token revocation while queued.


## Android account lifecycle contract

The provider account lifecycle is exposed without Compose dependencies:

- `NavidromeProviderAccountManager.connect` validates an HTTPS server URL and API key, performs an authenticated `ping`, discovers OpenSubsonic extensions on a best-effort basis, and only then persists account metadata plus the API key through the Keystore-backed repository.
- Existing accounts are updated by matching normalized server URL and username; otherwise a new opaque account ID is generated.
- `refresh` re-checks authentication and server capabilities without exposing credentials.
- `disconnect` removes encrypted credentials and account metadata.
- `NavidromeProviderViewModel` exposes a `StateFlow<NavidromeProviderUiState>` with account snapshots, busy state, and operation feedback. UI can call `connect`, `refresh`, `disconnect`, `reload`, and `clearMessages`.
- Persisted accounts are marked `NOT_VERIFIED` until a successful refresh in the current process/session; missing or undecryptable credentials are shown as `CREDENTIALS_UNAVAILABLE`. Do not display them as verified-connected based only on stored metadata.

The ViewModel is presentation-neutral. The design team owns the Compose Settings/provider-management surface and can collect its StateFlow lifecycle-aware. No Compose presentation files are modified by this contract.
