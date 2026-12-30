package org.sonora.android.mornye

import android.content.Context
import org.sonora.android.MornyePermissionPolicy
import org.sonora.android.MornyePermissionReview
import kotlinx.coroutines.CompletableDeferred
import java.util.zip.ZipInputStream
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

data class MornyeVerificationRequest(
    val extensionId: String,
    val displayName: String,
    val verificationOwner: String,
    val authUrl: String,
)

data class MornyeMetadataSearchResult(
    val id: String,
    val name: String,
    val artists: String,
    val albumName: String,
    val coverUrl: String,
    val durationMs: Long,
    val providerId: String,
)

data class MornyeLyricsExtension(
    val id: String,
    val displayName: String,
)

data class MornyeLyricsResult(
    val extensionId: String,
    val source: String,
    val syncType: String,
    val instrumental: Boolean,
    val lyrics: String,
)

data class MornyeProviderCatalogState(
    val loading: Boolean = false,
    val installing: Boolean = false,
    val providers: List<MornyeDownloadProvider> = emptyList(),
    val verificationRequests: List<MornyeVerificationRequest> = emptyList(),
    val lyricsExtensions: List<MornyeLyricsExtension> = emptyList(),
    val fetchingLyrics: Boolean = false,
    val lyricsResult: MornyeLyricsResult? = null,
    val lyricsError: String? = null,
    val searchingMetadata: Boolean = false,
    val metadataResults: List<MornyeMetadataSearchResult> = emptyList(),
    val metadataError: String? = null,
    val error: String? = null,
    val message: String? = null,
)

class MornyeProviderCatalogViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(MornyeProviderCatalogState())
    val state: StateFlow<MornyeProviderCatalogState> = mutableState.asStateFlow()

    fun refresh(context: Context, message: String? = null) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(loading = true, error = null, message = message)
            var owner: MornyeRuntimeOwner? = null
            try {
                val activeOwner = MornyeRuntimeOwner.create(appContext)
                owner = activeOwner
                val json = activeOwner.downloadProvidersJson(emptyList())
                val providers = MornyeProviderCatalogParser.parse(json)
                val installed = org.json.JSONArray(activeOwner.installedExtensionsJson())
                val lyricsExtensions = (0 until installed.length()).mapNotNull { index ->
                    val item = installed.optJSONObject(index) ?: return@mapNotNull null
                    val types = item.optJSONArray("types") ?: org.json.JSONArray()
                    val hasLyrics = (0 until types.length()).any { types.optString(it) == "lyrics_provider" }
                    if (!hasLyrics || !item.optBoolean("enabled")) return@mapNotNull null
                    val id = item.optString("id").trim()
                    if (id.isBlank()) return@mapNotNull null
                    MornyeLyricsExtension(
                        id = id,
                        displayName = item.optString("display_name").ifBlank { item.optString("name").ifBlank { id } },
                    )
                }
                // Ask enabled download providers for pending account challenges. Mornye
                // performs the signed-session preflight and returns a browser URL only
                // when a verification step is actually required.
                val verificationRequests = providers.mapNotNull { provider ->
                    runCatching {
                        val raw = activeOwner.pendingExtensionAuthJson(provider.id)
                        if (raw.isBlank()) return@runCatching null
                        val challenge = org.json.JSONObject(raw)
                        if (challenge.optBoolean("authenticated")) return@runCatching null
                        val authUrl = challenge.optString("auth_url")
                        val parsed = Uri.parse(authUrl)
                        if (parsed.scheme != "https" || parsed.host.isNullOrBlank() ||
                            parsed.userInfo != null || parsed.port !in listOf(-1, 443) ||
                            authUrl.length > 4096) return@runCatching null
                        MornyeVerificationRequest(
                            extensionId = provider.id,
                            displayName = provider.name,
                            verificationOwner = challenge.optString("verification_owner").ifBlank { provider.id },
                            authUrl = authUrl,
                        )
                    }.getOrNull()
                }
                mutableState.value = mutableState.value.copy(
                    loading = false,
                    providers = providers,
                    verificationRequests = verificationRequests,
                    lyricsExtensions = lyricsExtensions,
                    error = null,
                )
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    loading = false,
                    error = error.message ?: "Could not load Mornye providers",
                )
            } finally {
                withContext(Dispatchers.IO) { runCatching { owner?.close() } }
            }
        }
    }

    fun fetchLyricsFromExtension(context: Context, extensionId: String, track: String, artist: String) {
        val normalizedTrack = track.trim()
        val normalizedArtist = artist.trim()
        if (normalizedTrack.isBlank() || state.value.fetchingLyrics) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(
                fetchingLyrics = true,
                lyricsResult = null,
                lyricsError = null,
            )
            var owner: MornyeRuntimeOwner? = null
            try {
                val activeOwner = MornyeRuntimeOwner.create(appContext)
                owner = activeOwner
                val raw = activeOwner.lyricsFromExtensionJson(
                    extensionId = extensionId,
                    spotifyId = "",
                    track = normalizedTrack,
                    artist = normalizedArtist,
                    durationMs = 0L,
                )
                val json = org.json.JSONObject(raw)
                val result = MornyeLyricsResult(
                    extensionId = extensionId,
                    source = json.optString("source"),
                    syncType = json.optString("sync_type"),
                    instrumental = json.optBoolean("instrumental"),
                    lyrics = json.optString("lyrics"),
                )
                mutableState.value = mutableState.value.copy(
                    fetchingLyrics = false,
                    lyricsResult = result,
                    lyricsError = null,
                )
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    fetchingLyrics = false,
                    lyricsResult = null,
                    lyricsError = error.message ?: "Mornye lyrics lookup failed",
                )
            } finally {
                withContext(Dispatchers.IO) { runCatching { owner?.close() } }
            }
        }
    }

    private var metadataSearchJob: Job? = null

    fun clearMetadataSearch() {
        metadataSearchJob?.cancel()
        metadataSearchJob = null
        mutableState.value = mutableState.value.copy(
            searchingMetadata = false,
            metadataResults = emptyList(),
            metadataError = null,
        )
    }

    fun searchMetadata(context: Context, query: String) {
        val normalized = query.trim()
        if (normalized.isBlank()) {
            clearMetadataSearch()
            return
        }
        metadataSearchJob?.cancel()
        val appContext = context.applicationContext
        metadataSearchJob = viewModelScope.launch {
            mutableState.value = mutableState.value.copy(
                searchingMetadata = true,
                metadataResults = emptyList(),
                metadataError = null,
            )
            var owner: MornyeRuntimeOwner? = null
            try {
                val activeOwner = MornyeRuntimeOwner.create(appContext)
                owner = activeOwner
                val itemId = "metadata-search-${UUID.randomUUID()}"
                val json = activeOwner.searchMetadataProvidersJson(
                    query = normalized,
                    limit = 25,
                    includeExtensions = true,
                    itemId = itemId,
                    timeoutMs = 30_000u,
                )
                val array = org.json.JSONArray(json)
                val results = (0 until array.length()).mapNotNull { index ->
                    val value = array.optJSONObject(index) ?: return@mapNotNull null
                    val id = value.optString("id").trim()
                    val name = value.optString("name").trim()
                    if (id.isBlank() || name.isBlank()) return@mapNotNull null
                    val rawCover = value.optString("cover_url").ifBlank { value.optString("images") }
                    val cover = Uri.parse(rawCover).takeIf {
                        it.scheme == "https" && !it.host.isNullOrBlank() &&
                            it.userInfo == null && it.port in listOf(-1, 443)
                    }?.toString().orEmpty()
                    MornyeMetadataSearchResult(
                        id = id,
                        name = name,
                        artists = value.optString("artists"),
                        albumName = value.optString("album_name"),
                        coverUrl = cover,
                        durationMs = value.optLong("duration_ms").coerceAtLeast(0L),
                        providerId = value.optString("provider_id"),
                    )
                }.distinctBy { "${it.providerId}:${it.id}" }
                mutableState.value = mutableState.value.copy(
                    searchingMetadata = false,
                    metadataResults = results,
                    metadataError = null,
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    searchingMetadata = false,
                    metadataResults = emptyList(),
                    metadataError = error.message ?: "Online extension search failed",
                )
            } finally {
                withContext(Dispatchers.IO) { runCatching { owner?.close() } }
            }
        }
    }

    private val pending = MutableStateFlow<Pair<String, MornyePermissionReview>?>(null)
    internal val review = pending.asStateFlow()
    private var answer: CompletableDeferred<Boolean>? = null

    internal fun respond(accepted: Boolean) {
        answer?.complete(accepted)
    }

    fun installPackage(context: Context, uri: Uri, expectedHash: String = "", expectedId: String = "") {
        if (state.value.installing) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(installing = true, error = null, message = null)
            var owner: MornyeRuntimeOwner? = null
            var stagedPackage: File? = null
            try {
                val packageFile = withContext(Dispatchers.IO) {
                    val directory = File(appContext.cacheDir, "mornye/import")
                    if (!directory.exists() && !directory.mkdirs()) {
                        throw IOException("Could not create extension import directory")
                    }
                    val destination = File(directory, "extension-${UUID.randomUUID()}.mornye-ext")
                    stagedPackage = destination
                    val input = if (uri.scheme == "https") {
                        require(expectedHash.matches(Regex("[0-9a-f]{64}"))) { "A package checksum is required." }
                        val response = org.sonora.android.repoHttp.newCall(
                            okhttp3.Request.Builder().url(uri.toString()).build()
                        ).execute()
                        if (!response.isSuccessful) {
                            response.close()
                            throw IOException("Extension download failed")
                        }
                        response.body.byteStream()
                    } else appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("Could not open selected extension package")
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    java.security.DigestInputStream(input, digest).use { source ->
                        FileOutputStream(destination).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var total = 0L
                            while (true) {
                                val count = source.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > MAX_PACKAGE_BYTES) {
                                    throw IOException("Extension package exceeds the 100 MB import limit")
                                }
                                output.write(buffer, 0, count)
                            }
                            output.fd.sync()
                        }
                    }
                    if (expectedHash.isNotBlank() && digest.digest().joinToString("") { "%02x".format(it) } != expectedHash) {
                        throw IOException("Extension checksum mismatch")
                    }
                    if (destination.length() == 0L) throw IOException("Selected extension package is empty")
                    destination
                }
                val (id, permissions) = withContext(Dispatchers.IO) { inspectPackage(packageFile, expectedId) }
                val decision = CompletableDeferred<Boolean>()
                answer = decision
                pending.value = id to permissions
                val accepted = decision.await()
                pending.value = null
                if (!accepted || permissions.unsupported.isNotEmpty()) {
                    mutableState.value = mutableState.value.copy(installing = false, message = "Installation cancelled")
                    return@launch
                }
                val activeOwner = MornyeRuntimeOwner.create(appContext)
                owner = activeOwner
                val info = org.json.JSONObject(activeOwner.installPackage(packageFile.absolutePath))
                val installedId = info.getString("id")
                MornyePermissionPolicy.replaceGrants(appContext, installedId, permissions,
                    permissions.requests.associate { it.id to true })
                withContext(Dispatchers.IO) { activeOwner.close() }
                owner = null
                mutableState.value = mutableState.value.copy(installing = false)
                refresh(appContext, if (info.optBoolean("enabled")) "Installed $installedId"
                    else "Installed $installedId, but it is disabled.")
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    installing = false,
                    error = error.message ?: "Extension installation failed",
                )
            } finally {
                withContext(Dispatchers.IO) {
                    runCatching { owner?.close() }
                    stagedPackage?.delete()
                }
            }
        }
    }

    internal fun inspectPackage(file: File, expectedId: String): Pair<String, MornyePermissionReview> {
        var manifest: org.json.JSONObject? = null
        var size = 0L
        val paths = mutableSetOf<String>()
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            val buffer = ByteArray(8192)
            while (true) {
                val entry = zip.nextEntry ?: break
                val path = entry.name
                require(paths.size < 4096 && paths.add(path) && !path.startsWith("/") &&
                    !path.contains('\\') && ".." !in path.split('/') && ':' !in path) { "Unsafe archive path" }
                val isManifest = path.substringAfterLast('/') == "manifest.json"
                val bytes = if (isManifest) java.io.ByteArrayOutputStream() else null
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    size += count
                    require(size <= MAX_PACKAGE_BYTES) { "Expanded package exceeds 100 MB" }
                    if (bytes != null) {
                        require(bytes.size() + count <= 65536) { "Manifest too large" }
                        bytes.write(buffer, 0, count)
                    }
                }
                if (bytes != null) {
                    require(manifest == null) { "Multiple manifests" }
                    manifest = org.json.JSONObject(bytes.toString("UTF-8"))
                }
            }
        }
        val json = requireNotNull(manifest) { "Missing manifest" }
        val id = json.optString("name").ifBlank { json.optString("id") }
        require(id.isNotBlank() && (expectedId.isBlank() || expectedId == id)) { "Extension identity mismatch" }
        return id to MornyePermissionPolicy.parseManifest(json)
    }

    companion object {
        private const val MAX_PACKAGE_BYTES = 100L * 1024L * 1024L
    }
}
