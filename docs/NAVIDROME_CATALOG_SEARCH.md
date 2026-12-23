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
