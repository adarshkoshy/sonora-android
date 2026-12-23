package org.sonora.android.provider

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException

/**
 * A provider-qualified search hit. IDs are namespaced by account so equal Subsonic
 * song IDs on different servers never collide in Sonora's unified result list.
 */
data class ProviderSearchHit(
    val mediaId: String,
    val accountId: String,
    val accountName: String,
    val song: RemoteSong,
    /** Opaque URI only; the API key is resolved by ProviderDataSourceFactory at open time. */
    val playbackUri: String
)

data class ProviderSearchSourceState(
    val accountId: String,
    val accountName: String,
    val succeeded: Boolean,
    val resultCount: Int,
    val message: String? = null
)

data class ProviderSearchResponse(
    val hits: List<ProviderSearchHit>,
    val sources: List<ProviderSearchSourceState>
)

/**
 * Searches every connected Navidrome/OpenSubsonic account concurrently.
 *
 * This is the Android provider-side contract for the design UI's unified Search.
 * Local MediaStore results remain owned by AudioLibrary and can be combined by
 * the presentation layer without making this repository depend on Compose.
 */
class NavidromeCatalogSearchRepository(
    private val providers: NavidromeProviderRepository
) {
    suspend fun search(query: String, countPerProvider: Int = 30): ProviderSearchResponse {
        val normalized = query.trim()
        require(normalized.isNotEmpty()) { "Search query cannot be blank" }
        require(normalized.length <= MAX_QUERY_LENGTH) { "Search query is too long" }
        require(countPerProvider in 1..MAX_RESULTS_PER_PROVIDER) { "Invalid result limit" }

        val accounts = providers.connectedAccounts()
        if (accounts.isEmpty()) return ProviderSearchResponse(emptyList(), emptyList())

        val results = coroutineScope {
            accounts.map { account ->
                async {
                    val task = isolateProviderSearchTask {
                    val client = providers.client(account.id)
                    if (client == null) {
                        Triple(
                            account,
                            ProviderSearchSourceState(
                                accountId = account.id,
                                accountName = account.displayName,
                                succeeded = false,
                                resultCount = 0,
                                message = "Reconnect this provider"
                            ),
                            emptyList()
                        )
                    } else {
                        when (val result = client.searchSongs(normalized, countPerProvider)) {
                            is ProviderResult.Success -> {
                                val hits = result.value.map { song -> song.toSearchHit(account) }
                                Triple(
                                    account,
                                    ProviderSearchSourceState(
                                        account.id, account.displayName, true, hits.size
                                    ),
                                    hits
                                )
                            }
                            is ProviderResult.Failure -> Triple(
                                account,
                                ProviderSearchSourceState(
                                    account.id,
                                    account.displayName,
                                    false,
                                    0,
                                    result.error.message ?: "Provider search failed"
                                ),
                                emptyList()
                            )
                        }
                    }
                    }
                    task.getOrElse { error ->
                        // Keystore/account lookup and hit mapping can fail outside the
                        // client's ProviderResult wrapper. Isolate those failures so one
                        // broken account cannot cancel successful searches elsewhere.
                        Triple(
                            account,
                            ProviderSearchSourceState(
                                account.id,
                                account.displayName,
                                false,
                                0,
                                error.message ?: "Provider search failed"
                            ),
                            emptyList()
                        )
                    }
                }
            }.awaitAll()
        }

        return ProviderSearchResponse(
            hits = results.flatMap { it.third },
            sources = results.map { it.second }
        )
    }

    private fun RemoteSong.toSearchHit(account: ProviderAccount): ProviderSearchHit =
        ProviderSearchHit(
            mediaId = stableMediaId(account.id, id),
            accountId = account.id,
            accountName = account.displayName,
            song = this,
            playbackUri = ProviderStreamRequestFactory.opaqueUri(account.id, id).toString()
        )

    internal companion object {
        const val MAX_QUERY_LENGTH = 200
        const val MAX_RESULTS_PER_PROVIDER = 100

        fun stableMediaId(accountId: String, songId: String): String {
            require(accountId.isNotBlank() && songId.isNotBlank())
            return "navidrome:${accountId.length}:$accountId:$songId"
        }
    }
}


/**
 * Converts an account-local failure to a value while preserving structured
 * coroutine cancellation. Keeping this helper isolated makes the fan-out policy
 * independently testable without Android Keystore or a live server.
 */
internal suspend fun <T> isolateProviderSearchTask(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }
