# Navidrome catalog browsing

The Android provider layer supports account-qualified artist, album and song
catalogue models without coupling provider logic to Compose.

## Browse operations

- `NavidromeCatalogRepository.browseArtists()` fans out artist index requests
  across connected accounts.
- `browseAlbums(type, size, offset)` supports Subsonic album-list ordering and
  bounded pagination per account.
- `artistAlbums(accountId, artistId)` fetches the selected artist's albums.
- `albumSongs(accountId, albumId)` fetches album tracks and returns opaque
  playback URIs for Media3 queue items.

Multi-account index operations retain successful account results when another
server fails. Each source includes an independent success state, result count
and safe error message. Detail operations are scoped to the account that owns
the selected remote ID; callers must retain the account ID when navigating
from an artist or album.

## Identity and credentials

Artist, album and song MediaItem IDs are type-qualified and account-namespaced.
This prevents collisions when servers reuse the same remote IDs. Queue URIs
contain only the provider account ID and remote song ID. API keys are resolved
from the encrypted account store at stream-open time by
`ProviderDataSourceFactory`; they are not included in catalog models or
persisted MediaItem URIs.

## Remaining validation

No live Navidrome server is configured in CI. Authentication, album/artist
payload compatibility, stream range/seek behavior, server transcoding and
physical-device playback still require integration testing against real
Navidrome/OpenSubsonic instances.
