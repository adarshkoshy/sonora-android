package org.sonora.android.provider

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Account-qualified catalog models for remote browsing and queue construction. */
data class ProviderArtistHit(
    val mediaId: String,
    val accountId: String,
    val accountName: String,
    val artist: RemoteArtist
)

data class ProviderAlbumHit(
    val mediaId: String,
    val accountId: String,
    val accountName: String,
    val album: RemoteAlbum
)

data class ProviderSongHit(
    val mediaId: String,
    val accountId: String,
    val accountName: String,
    val song: RemoteSong,
    val playbackUri: String
)

data class ProviderCatalogSourceState(
    val accountId: String,
    val accountName: String,
    val succeeded: Boolean,
    val resultCount: Int,
    val message: String? = null
)

data class ProviderCatalogResponse<T>(
    val items: List<T>,
    val sources: List<ProviderCatalogSourceState>
)

/**
 * Multi-account Navidrome/OpenSubsonic browse facade. A failed server is reported
 * independently so healthy accounts remain browseable.
 */
class NavidromeCatalogRepository(private val providers: NavidromeProviderRepository) {
    suspend fun browseArtists(): ProviderCatalogResponse<ProviderArtistHit> =
        browseAcrossAccounts(
            request = { client -> client.browseArtists() },
            map = { account, artist ->
                ProviderArtistHit(artistMediaId(account.id, artist.id), account.id, account.displayName, artist)
            }
        )

    suspend fun browseAlbums(
        type: String = "alphabeticalByName",
        size: Int = 50,
        offset: Int = 0
    ): ProviderCatalogResponse<ProviderAlbumHit> =
        browseAcrossAccounts(
            request = { client -> client.browseAlbums(type, size, offset) },
            map = { account, album ->
                ProviderAlbumHit(albumMediaId(account.id, album.id), account.id, account.displayName, album)
            }
        )

    suspend fun artistAlbums(accountId: String, artistId: String): ProviderResult<List<ProviderAlbumHit>> {
        val account = providers.connectedAccounts().firstOrNull { it.id == accountId }
            ?: return ProviderResult.Failure(ProviderError.Authentication("Provider account is unavailable"))
        val client = providers.client(accountId)
            ?: return ProviderResult.Failure(ProviderError.Authentication("Reconnect this provider"))
        return when (val result = client.getArtistAlbums(artistId)) {
            is ProviderResult.Success -> ProviderResult.Success(result.value.map { album ->
                ProviderAlbumHit(albumMediaId(account.id, album.id), account.id, account.displayName, album)
            })
            is ProviderResult.Failure -> result
        }
    }

    suspend fun albumSongs(accountId: String, albumId: String): ProviderResult<List<ProviderSongHit>> {
        val account = providers.connectedAccounts().firstOrNull { it.id == accountId }
            ?: return ProviderResult.Failure(ProviderError.Authentication("Provider account is unavailable"))
        val client = providers.client(accountId)
            ?: return ProviderResult.Failure(ProviderError.Authentication("Reconnect this provider"))
        return when (val result = client.getAlbumSongs(albumId)) {
            is ProviderResult.Success -> ProviderResult.Success(result.value.map { song ->
                ProviderSongHit(
                    songMediaId(account.id, song.id),
                    account.id,
                    account.displayName,
                    song,
                    ProviderStreamRequestFactory.opaqueUri(account.id, song.id).toString()
                )
            })
            is ProviderResult.Failure -> result
        }
    }

    private suspend fun <R, T> browseAcrossAccounts(
        request: suspend (NavidromeClient) -> ProviderResult<List<R>>,
        map: (ProviderAccount, R) -> T
    ): ProviderCatalogResponse<T> {
        val accounts = providers.connectedAccounts()
        if (accounts.isEmpty()) return ProviderCatalogResponse(emptyList(), emptyList())
        val results = coroutineScope {
            accounts.map { account ->
                async {
                    val outcome = isolateProviderSearchTask {
                        val client = providers.client(account.id)
                            ?: return@isolateProviderSearchTask Pair(
                                ProviderCatalogSourceState(
                                    account.id, account.displayName, false, 0, "Reconnect this provider"
                                ),
                                emptyList<T>()
                            )
                        when (val result = request(client)) {
                            is ProviderResult.Success -> {
                                val items = result.value.map { map(account, it) }
                                Pair(
                                    ProviderCatalogSourceState(account.id, account.displayName, true, items.size),
                                    items
                                )
                            }
                            is ProviderResult.Failure -> Pair(
                                ProviderCatalogSourceState(
                                    account.id, account.displayName, false, 0,
                                    result.error.message ?: "Catalog request failed"
                                ),
                                emptyList<T>()
                            )
                        }
                    }
                    outcome.getOrElse { error ->
                        Pair(
                            ProviderCatalogSourceState(
                                account.id, account.displayName, false, 0,
                                error.message ?: "Catalog request failed"
                            ),
                            emptyList<T>()
                        )
                    }
                }
            }.awaitAll()
        }
        return ProviderCatalogResponse(
            items = results.flatMap { it.second },
            sources = results.map { it.first }
        )
    }

    internal companion object {
        fun artistMediaId(accountId: String, artistId: String) = namespacedId("artist", accountId, artistId)
        fun albumMediaId(accountId: String, albumId: String) = namespacedId("album", accountId, albumId)
        fun songMediaId(accountId: String, songId: String) = namespacedId("song", accountId, songId)

        private fun namespacedId(kind: String, accountId: String, remoteId: String): String {
            require(accountId.isNotBlank() && remoteId.isNotBlank())
            return "navidrome:$kind:${accountId.length}:$accountId:$remoteId"
        }
    }
}
