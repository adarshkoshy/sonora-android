package org.sonora.android.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Authenticated Subsonic parameters, including the API key, are sent in POST bodies, never URLs. */
class NavidromeClient(
    private val account: ProviderAccount,
    private val apiKey: String,
    private val clientName: String = "Sonora",
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
) {
    init { require(apiKey.isNotBlank()) }

    suspend fun discoverExtensions(): ProviderResult<List<ProviderExtension>> =
        request("getOpenSubsonicExtensions", authenticated = false) { response ->
            val array = response.optJSONArray("openSubsonicExtensions") ?: JSONArray()
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val versions = item.optJSONArray("versions") ?: JSONArray()
                    add(ProviderExtension(item.optString("name"),
                        (0 until versions.length()).mapNotNull { versions.optInt(it).takeIf { v -> v > 0 } }))
                }
            }
        }

    suspend fun ping(): ProviderResult<ProviderServerInfo> = request("ping") { response ->
        ProviderServerInfo(
            response.optString("type").takeIf(String::isNotBlank),
            response.optString("serverVersion").takeIf(String::isNotBlank),
            response.optString("version", "1.16.1"),
            response.optBoolean("openSubsonic"),
            emptyList()
        )
    }

    suspend fun browseArtists(): ProviderResult<List<RemoteArtist>> =
        request("getArtists") { response ->
            val indices = response.optJSONObject("artists")?.optJSONArray("index") ?: JSONArray()
            buildList {
                for (i in 0 until indices.length()) {
                    val artists = indices.optJSONObject(i)?.optJSONArray("artist") ?: continue
                    for (j in 0 until artists.length()) {
                        val artist = artists.optJSONObject(j) ?: continue
                        val id = artist.optString("id").takeIf(String::isNotBlank) ?: continue
                        add(RemoteArtist(id, artist.optString("name", "Unknown artist"),
                            artist.optInt("albumCount").takeIf { it > 0 }))
                    }
                }
            }
        }

    suspend fun browseAlbums(
        type: String = "alphabeticalByName",
        size: Int = 50,
        offset: Int = 0
    ): ProviderResult<List<RemoteAlbum>> {
        val supportedTypes = setOf("random", "newest", "highest", "frequent", "recent",
            "alphabeticalByName", "alphabeticalByArtist", "byYear", "byGenre")
        if (type !in supportedTypes || size !in 1..500 || offset < 0)
            return ProviderResult.Failure(ProviderError.InvalidConfiguration("Invalid album browse options"))
        return request("getAlbumList2", mapOf("type" to type, "size" to size.toString(),
            "offset" to offset.toString())) { response ->
            val albums = response.optJSONObject("albumList2")?.optJSONArray("album") ?: JSONArray()
            buildList {
                for (i in 0 until albums.length()) {
                    val album = albums.optJSONObject(i) ?: continue
                    val id = album.optString("id").takeIf(String::isNotBlank) ?: continue
                    add(RemoteAlbum(id, album.optString("name", "Unknown album"),
                        album.optString("artist").takeIf(String::isNotBlank),
                        album.optInt("songCount").takeIf { it > 0 },
                        album.optString("coverArt").takeIf(String::isNotBlank)))
                }
            }
        }
    }

    suspend fun getArtistAlbums(artistId: String): ProviderResult<List<RemoteAlbum>> {
        if (artistId.isBlank()) return ProviderResult.Failure(
            ProviderError.InvalidConfiguration("Artist ID cannot be blank"))
        return request("getArtist", mapOf("id" to artistId)) { response ->
            val albums = response.optJSONObject("artist")?.optJSONArray("album") ?: JSONArray()
            buildList {
                for (i in 0 until albums.length()) {
                    val album = albums.optJSONObject(i) ?: continue
                    val id = album.optString("id").takeIf(String::isNotBlank) ?: continue
                    add(RemoteAlbum(id, album.optString("name", "Unknown album"),
                        album.optString("artist").takeIf(String::isNotBlank),
                        album.optInt("songCount").takeIf { it > 0 },
                        album.optString("coverArt").takeIf(String::isNotBlank)))
                }
            }
        }
    }

    suspend fun getAlbumSongs(albumId: String): ProviderResult<List<RemoteSong>> {
        if (albumId.isBlank()) return ProviderResult.Failure(
            ProviderError.InvalidConfiguration("Album ID cannot be blank"))
        return request("getAlbum", mapOf("id" to albumId)) { response ->
            val songs = response.optJSONObject("album")?.optJSONArray("song") ?: JSONArray()
            buildList {
                for (i in 0 until songs.length()) {
                    val song = songs.optJSONObject(i) ?: continue
                    val id = song.optString("id").takeIf(String::isNotBlank) ?: continue
                    add(RemoteSong(id, song.optString("title", "Unknown title"),
                        song.optString("artist").takeIf(String::isNotBlank),
                        song.optString("album").takeIf(String::isNotBlank),
                        song.optLong("duration").takeIf { it > 0 },
                        song.optString("coverArt").takeIf(String::isNotBlank)))
                }
            }
        }
    }

    suspend fun searchSongs(query: String, count: Int = 50, offset: Int = 0): ProviderResult<List<RemoteSong>> {
        if (query.isBlank() || count !in 1..500 || offset < 0)
            return ProviderResult.Failure(ProviderError.InvalidConfiguration("Invalid search query or pagination"))
        return request("search3", mapOf("query" to query, "songCount" to count.toString(),
            "songOffset" to offset.toString(), "albumCount" to "0", "artistCount" to "0")) { response ->
            val songs = response.optJSONObject("searchResult3")?.optJSONArray("song") ?: JSONArray()
            buildList {
                for (i in 0 until songs.length()) {
                    val song = songs.optJSONObject(i) ?: continue
                    val id = song.optString("id").takeIf(String::isNotBlank) ?: continue
                    add(RemoteSong(id, song.optString("title", "Unknown title"),
                        song.optString("artist").takeIf(String::isNotBlank),
                        song.optString("album").takeIf(String::isNotBlank),
                        song.optLong("duration").takeIf { it > 0 },
                        song.optString("coverArt").takeIf(String::isNotBlank)))
                }
            }
        }
    }

    private suspend fun <T> request(
        endpoint: String,
        parameters: Map<String, String> = emptyMap(),
        authenticated: Boolean = true,
        parse: (JSONObject) -> T
    ): ProviderResult<T> = withContext(Dispatchers.IO) {
        val base = normalizeNavidromeBaseUrl(account.baseUrl) ?: return@withContext ProviderResult.Failure(
            ProviderError.InvalidConfiguration("Server URL must be a valid HTTPS URL"))
        val connection = try {
            connectionFactory(URL("$base/rest/$endpoint")).apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                setRequestProperty("User-Agent", "Sonora/0.1")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return@withContext ProviderResult.Failure(ProviderError.Network(error.message ?: "Connection failed"))
        }
        try {
            val fields = linkedMapOf("f" to "json", "v" to "1.16.1", "c" to clientName).apply {
                putAll(parameters)
                if (authenticated) put("apiKey", apiKey)
            }
            val body = fields.entries.joinToString("&") { (key, value) ->
                "${encode(key)}=${encode(value)}"
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) return@withContext ProviderResult.Failure(
                ProviderError.Network("Server returned HTTP $status"))
            val raw = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(raw).optJSONObject("subsonic-response")
                ?: return@withContext ProviderResult.Failure(ProviderError.InvalidResponse("Missing response envelope"))
            if (root.optString("status") != "ok") {
                val error = root.optJSONObject("error")
                val code = error?.optInt("code") ?: -1
                val message = error?.optString("message").orEmpty().ifBlank { "Provider request failed" }
                val failure = if (code in listOf(40, 43, 44)) ProviderError.Authentication(message)
                    else ProviderError.Api(code, message)
                return@withContext ProviderResult.Failure(failure)
            }
            ProviderResult.Success(parse(root))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            ProviderResult.Failure(ProviderError.Network(error.message ?: "Provider request failed"))
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())
}

/** Accept HTTPS origins (including reverse-proxy base paths), but never user-info or cleartext URLs. */
internal fun normalizeNavidromeBaseUrl(value: String): String? {
    val trimmed = value.trim().trimEnd('/')
    val url = runCatching { URL(trimmed) }.getOrNull() ?: return null
    if (url.protocol != "https" || url.host.isNullOrBlank() || url.userInfo != null || url.query != null || url.ref != null) return null
    return trimmed.removeSuffix("/rest")
}
