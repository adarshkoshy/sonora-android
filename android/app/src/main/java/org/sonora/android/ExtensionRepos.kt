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
import org.json.JSONObject
import org.sonora.android.echo.EchoPackage

internal data class RepoEntry(val name: String, val url: String, val digest: String, val echo: EchoPackage?, val identifier: String = "")
internal data class RepoState(
    val sources: Map<String, List<RepoEntry>> = emptyMap(),
    val loading: Boolean = false,
    val error: String? = null
)

internal val repoHttp = OkHttpClient.Builder().followSslRedirects(false)
    .callTimeout(45, java.util.concurrent.TimeUnit.SECONDS).build()

internal fun readIndex(url: String, json: String): List<RepoEntry> {
    val base = url.toHttpUrl()
    val entries = JSONObject(json).getJSONArray("extensions")
    return (0 until entries.length()).mapNotNull { i ->
        val item = entries.optJSONObject(i) ?: return@mapNotNull null
        val path = sequenceOf("download_url", "downloadUrl", "url").map { item.optString(it) }
            .firstOrNull { it.isNotBlank() } ?: return@mapNotNull null
        val link = base.resolve(path)?.takeIf { it.isHttps } ?: return@mapNotNull null
        val echo = EchoPackage.entries.find { it.url == link.toString() }
        if (echo == null && link.encodedPath.endsWith(".eapk", true)) return@mapNotNull null
        val hash = sequenceOf("sha256", "checksum_sha256", "checksumSha256", "checksum")
            .map { item.optString(it).trim().lowercase().removePrefix("sha256:") }
            .firstOrNull { it.isNotEmpty() }.orEmpty()
        if (hash.isNotBlank() && !hash.matches(Regex("[0-9a-f]{64}"))) return@mapNotNull null
        RepoEntry(echo?.label ?: item.optString("name").ifBlank { item.optString("id") }
            .ifBlank { link.pathSegments.last() }, link.toString(), echo?.digest ?: hash, echo, item.optString("id").ifBlank { item.optString("identifier") })
    }.distinctBy { it.url }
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
                        if (pkg != null) return@runCatching listOf(RepoEntry(pkg.label, pkg.url, pkg.digest, pkg))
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
                    error = "Couldn’t load repository. Use an HTTPS Mornye index or a supported Echo GitHub URL."
                }
            }
            prefs.edit().putStringSet("urls", sources.keys.toSet()).apply()
            mutable.value = RepoState(sources, error = error)
        }
    }
}
