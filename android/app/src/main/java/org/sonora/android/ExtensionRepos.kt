package org.sonora.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.sonora.android.echo.EchoPackage

/**
 * A catalog entry is descriptive metadata, not proof that its package is safe or loadable.
 * Mornye entries point at verified .sflx assets; Echo entries point at release metadata and
 * must be resolved to a verified .eapk/.apk before they can be installed.
 */
internal data class RepoEntry(
    val name: String,
    val url: String,
    val digest: String,
    val echo: EchoPackage?,
    val identifier: String = "",
    val sourceKind: String = "unknown",
    val category: String = "",
    val description: String = "",
    val iconUrl: String = "",
    val version: String = "",
    val minAppVersion: String = "",
    val tags: List<String> = emptyList(),
    val releaseMetadataUrl: String = "",
    val packageUrl: String = ""
)

internal data class RepoState(
    val sources: Map<String, List<RepoEntry>> = emptyMap(),
    val loading: Boolean = false,
    val error: String? = null,
    val echoReleases: Map<String, List<EchoReleaseAsset>> = emptyMap(),
    val resolvingEcho: Set<String> = emptySet(),
    val echoReleaseErrors: Map<String, String> = emptyMap()
)

internal val repoHttp = OkHttpClient.Builder().followSslRedirects(false)
    .callTimeout(45, java.util.concurrent.TimeUnit.SECONDS).build()

internal fun readIndex(url: String, json: String): List<RepoEntry> {
    val base = url.toHttpUrl()
    val entries = when {
        json.trimStart().startsWith("[") -> JSONArray(json)
        else -> JSONObject(json).optJSONArray("extensions") ?: JSONArray()
    }
    return (0 until entries.length()).mapNotNull { i ->
        val item = entries.optJSONObject(i) ?: return@mapNotNull null
        val isEcho = item.has("updateUrl") || item.has("type")
        val packagePath = sequenceOf("download_url", "downloadUrl", "package_url", "packageUrl")
            .map { item.optString(it).trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        val releasePath = item.optString("updateUrl").trim()
        val sourcePath = if (isEcho) releasePath else packagePath.ifBlank { item.optString("url").trim() }
        if (sourcePath.isBlank()) return@mapNotNull null
        val link = base.resolve(sourcePath)?.takeIf { it.isHttps } ?: return@mapNotNull null
        val packageLink = packagePath.takeIf { it.isNotBlank() }?.let {
            base.resolve(it)?.takeIf { resolved -> resolved.isHttps }?.toString()
        }.orEmpty()
        val echo = EchoPackage.entries.find { it.url == link.toString() }
        if (echo == null && !isEcho && link.encodedPath.endsWith(".eapk", true)) return@mapNotNull null
        val hash = sequenceOf("sha256", "checksum_sha256", "checksumSha256", "checksum")
            .map { item.optString(it).trim().lowercase().removePrefix("sha256:") }
            .firstOrNull { it.isNotEmpty() }.orEmpty()
        if (hash.isNotBlank() && !hash.matches(Regex("[0-9a-f]{64}"))) return@mapNotNull null
        val tagsJson = item.optJSONArray("tags")
        val tags = if (tagsJson == null) emptyList() else
            (0 until tagsJson.length()).mapNotNull { tagsJson.optString(it).takeIf(String::isNotBlank) }
        val displayName = item.optString("display_name").ifBlank {
            item.optString("name").ifBlank { item.optString("id") }
        }
        RepoEntry(
            name = echo?.label ?: displayName.ifBlank { link.pathSegments.last() },
            url = link.toString(),
            digest = echo?.digest ?: hash,
            echo = echo,
            identifier = item.optString("id").ifBlank { item.optString("identifier") },
            sourceKind = if (isEcho) "echo" else "mornye",
            category = item.optString("category").ifBlank { item.optString("type") },
            description = item.optString("description").ifBlank { item.optString("subtitle") },
            iconUrl = item.optString("icon_url").ifBlank { item.optString("iconUrl") },
            version = item.optString("version"),
            minAppVersion = item.optString("min_app_version"),
            tags = tags,
            releaseMetadataUrl = if (isEcho) link.toString() else "",
            packageUrl = packageLink
        )
    }.distinctBy { it.identifier.ifBlank { it.url } }
}

internal class ExtensionRepos(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("extension_repositories", 0)
    private val mutable = MutableStateFlow(RepoState())
    val state = mutable.asStateFlow()

    init {
        val urls = prefs.getStringSet("urls", emptySet()).orEmpty()
        if (urls.isNotEmpty()) load(urls)
    }

    fun remove(url: String) {
        val remaining = state.value.sources - url
        prefs.edit().putStringSet("urls", remaining.keys.toSet()).apply()
        mutable.value = RepoState(remaining)
    }

    fun add(url: String) = load(setOf(url.trim().trimEnd('/')))

    /** Resolve only GitHub latest-release metadata. This previews candidates; it never downloads or installs. */
    fun resolveEchoRelease(entry: RepoEntry) {
        val endpoint = entry.releaseMetadataUrl
        if (entry.sourceKind != "echo" || !isSupportedEchoReleaseEndpoint(endpoint)) {
            mutable.value = state.value.copy(
                echoReleaseErrors = state.value.echoReleaseErrors + (entry.identifier to "Unsupported release metadata URL.")
            )
            return
        }
        if (entry.identifier in state.value.resolvingEcho) return
        mutable.value = state.value.copy(
            resolvingEcho = state.value.resolvingEcho + entry.identifier,
            echoReleaseErrors = state.value.echoReleaseErrors - entry.identifier
        )
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    repoHttp.newCall(Request.Builder().url(endpoint).header("Accept", "application/vnd.github+json").build())
                        .execute().use { response ->
                            require(response.isSuccessful) { "Release lookup failed (HTTP ${response.code})." }
                            val source = response.body.source()
                            require(!source.request(1_048_577)) { "Release metadata exceeds the 1 MiB limit." }
                            parseEchoReleaseAssets(source.readUtf8())
                        }
                }
            }
            val current = state.value
            val key = entry.identifier.ifBlank { endpoint }
            mutable.value = current.copy(
                resolvingEcho = current.resolvingEcho - entry.identifier,
                echoReleases = result.getOrNull()?.let { current.echoReleases + (key to it) } ?: current.echoReleases,
                echoReleaseErrors = result.exceptionOrNull()?.let {
                    current.echoReleaseErrors + (entry.identifier to (it.message ?: "Could not resolve release metadata."))
                } ?: current.echoReleaseErrors
            )
        }
    }

    private fun load(urls: Set<String>) {
        if (state.value.loading) return
        mutable.value = state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            val sources = state.value.sources.toMutableMap()
            var error: String? = null
            for (url in urls) {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val pkg = EchoPackage.entries.find {
                            url == it.url || url == it.url.substringBefore("/releases/")
                        }
                        if (pkg != null) return@runCatching listOf(
                            RepoEntry(pkg.label, pkg.url, pkg.digest, pkg, sourceKind = "echo")
                        )
                        val entered = url.toHttpUrl()
                        require(entered.isHttps && entered.username.isEmpty() && entered.password.isEmpty())
                        val address = if (entered.host == "github.com" && entered.pathSegments.size == 2) {
                            val (owner, name) = entered.pathSegments
                            val repo = name.removeSuffix(".git")
                            require(listOf(owner, repo).all { it.matches(Regex("[A-Za-z0-9_.-]+")) })
                            "https://raw.githubusercontent.com/$owner/$repo/HEAD/registry.json".toHttpUrl()
                        } else entered
                        require(address.isHttps && address.username.isEmpty() && address.password.isEmpty())
                        repoHttp.newCall(Request.Builder().url(address).build()).execute().use {
                            require(it.isSuccessful)
                            val source = it.body.source()
                            require(!source.request(2_097_153))
                            readIndex(it.request.url.toString(), source.readUtf8()).also { list -> require(list.isNotEmpty()) }
                        }
                    }
                }
                result.onSuccess { sources[url] = it }.onFailure {
                    if (url in prefs.getStringSet("urls", emptySet()).orEmpty()) sources.putIfAbsent(url, emptyList())
                    error = "Couldn’t load repository. Use an HTTPS Mornye index or a supported Echo catalog URL."
                }
            }
            prefs.edit().putStringSet("urls", sources.keys.toSet()).apply()
            mutable.value = RepoState(sources, error = error)
        }
    }
}
