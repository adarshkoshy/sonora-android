package org.sonora.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal data class MornyeExtension(
    val id: String,
    val name: String,
    val version: String?,
    val description: String?,
    val category: String?,
    val downloadUrl: String?
)

internal data class MornyeRepository(
    val sourceUrl: String,
    val registryUrl: String,
    val name: String,
    val version: String?,
    val updatedAt: String?,
    val extensions: List<MornyeExtension>
)

internal object MornyeRepositoryClient {
    private const val MAX_RESPONSE_BYTES = 1_048_576

    fun load(source: String): MornyeRepository {
        val registryUrl = resolveRegistryUrl(source)
        val json = JSONObject(readHttps(registryUrl))
        val extensionsJson = json.optJSONArray("extensions") ?: JSONArray()
        val extensions = buildList {
            for (index in 0 until extensionsJson.length()) {
                val item = extensionsJson.optJSONObject(index) ?: continue
                val id = item.firstString("id", "identifier") ?: continue
                add(
                    MornyeExtension(
                        id = id,
                        name = item.firstString("displayName", "display_name", "name") ?: id,
                        version = item.firstString("version"),
                        description = item.firstString("description"),
                        category = item.firstString("category"),
                        downloadUrl = item.firstString("downloadUrl", "download_url")
                    )
                )
            }
        }
        return MornyeRepository(
            sourceUrl = source,
            registryUrl = registryUrl,
            name = json.firstString("name") ?: URL(registryUrl).host,
            version = json.firstString("version"),
            updatedAt = json.firstString("updated_at", "updatedAt"),
            extensions = extensions
        )
    }

    private fun resolveRegistryUrl(source: String): String {
        val uri = URL(source.trim())
        require(uri.protocol.equals("https", ignoreCase = true)) { "Only HTTPS repository URLs are supported." }
        return when (uri.host.lowercase()) {
            "github.com" -> {
                val parts = uri.path.trim('/').split('/')
                require(parts.size >= 2) { "Enter a GitHub repository URL or a direct registry.json URL." }
                val owner = parts[0]
                val repo = parts[1].removeSuffix(".git")
                val metadata = JSONObject(readHttps("https://api.github.com/repos/$owner/$repo"))
                val branch = metadata.optString("default_branch").takeIf { it.isNotBlank() }
                    ?: error("GitHub did not return a default branch.")
                "https://raw.githubusercontent.com/$owner/$repo/$branch/registry.json"
            }
            "raw.githubusercontent.com", "api.github.com" -> uri.toString()
            else -> uri.toString().also {
                require(uri.path.endsWith("registry.json", ignoreCase = true)) {
                    "For non-GitHub hosts, provide the full HTTPS registry.json URL."
                }
            }
        }
    }

    private fun readHttps(address: String): String {
        val url = URL(address)
        require(url.protocol.equals("https", ignoreCase = true)) { "Only HTTPS requests are allowed." }
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Sonora-Android")
        }
        try {
            val code = connection.responseCode
            if (code in 300..399) error("Repository redirects are not followed. Use its final HTTPS registry URL.")
            if (code !in 200..299) error("Repository request failed (HTTP $code).")
            val stream = connection.inputStream
            val bytes = stream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_RESPONSE_BYTES) { "Repository registry exceeds the 1 MB limit." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            return bytes.toString(Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.firstString(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key -> optString(key).takeIf { it.isNotBlank() && it != "null" } }
}

@Composable
internal fun SonoraExtensionsScreen() {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("sonora_extension_repositories", android.content.Context.MODE_PRIVATE) }
    val savedUrls = remember {
        mutableStateListOf<String>().apply {
            addAll(preferences.getStringSet("repositories", emptySet())?.toList().orEmpty().sorted())
        }
    }
    val repositories = remember { mutableStateListOf<MornyeRepository>() }
    var input by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun persist() {
        preferences.edit().putStringSet("repositories", savedUrls.toSet()).apply()
    }
    fun refreshAll() {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            val loaded = mutableListOf<MornyeRepository>()
            val failures = mutableListOf<String>()
            savedUrls.toList().forEach { url ->
                runCatching { withContext(Dispatchers.IO) { MornyeRepositoryClient.load(url) } }
                    .onSuccess { loaded += it }
                    .onFailure { failures += "$url: ${it.message ?: "Unable to load"}" }
            }
            repositories.clear()
            repositories.addAll(loaded)
            error = failures.takeIf { it.isNotEmpty() }?.joinToString("\n")
            loading = false
        }
    }

    LaunchedEffect(Unit) { if (savedUrls.isNotEmpty()) refreshAll() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Extension repositories", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = SonoraInk)
            Text("Browse Mornye-compatible registries. Catalog only — extensions are not installed or executed yet.", color = SonoraMuted, fontSize = 13.sp)
        }
        item {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("GitHub repository or registry.json URL") },
                placeholder = { Text("https://github.com/owner/repository") }
            )
            Button(
                onClick = {
                    val url = input.trim().trimEnd('/')
                    if (url.isNotBlank() && url !in savedUrls) {
                        savedUrls.add(url)
                        persist()
                        input = ""
                        notice = null
                        refreshAll()
                    }
                },
                enabled = input.isNotBlank() && !loading,
                modifier = Modifier.fillMaxWidth()
            ) { Icon(Icons.Rounded.Extension, null); Text("  Add repository") }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your repositories", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = ::refreshAll, enabled = !loading && savedUrls.isNotEmpty()) {
                    Icon(Icons.Rounded.Refresh, "Refresh repositories")
                }
            }
            if (loading) CircularProgressIndicator()
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            notice?.let { Text(it, color = SonoraMuted, fontSize = 12.sp) }
            if (savedUrls.isEmpty()) Text("Add a Mornye repository to browse its extension catalog.", color = SonoraMuted, fontSize = 13.sp)
        }
        items(repositories, key = { it.sourceUrl }) { repository ->
            Card(colors = CardDefaults.cardColors(containerColor = SonoraPanel), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(repository.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(
                                listOfNotNull(repository.version?.let { "v$it" }, repository.updatedAt?.let { "Updated $it" }).joinToString(" · ").ifBlank { repository.registryUrl },
                                color = SonoraMuted,
                                fontSize = 11.sp
                            )
                        }
                        IconButton(onClick = {
                            savedUrls.remove(repository.sourceUrl)
                            persist()
                            repositories.remove(repository)
                        }) { Icon(Icons.Rounded.DeleteOutline, "Remove repository", tint = SonoraMuted) }
                    }
                    Text("${repository.extensions.size} extensions", color = SonoraAccent, fontSize = 12.sp)
                    repository.extensions.forEach { extension ->
                        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(extension.name, fontWeight = FontWeight.Medium)
                            Text(
                                listOfNotNull(extension.version?.let { "v$it" }, extension.category, extension.id).joinToString(" · "),
                                color = SonoraMuted,
                                fontSize = 11.sp
                            )
                            extension.description?.let { Text(it, color = SonoraMuted, fontSize = 12.sp) }
                        }
                    }
                    Text("Catalog metadata only — no package downloaded or code executed.", color = SonoraMuted, fontSize = 10.sp)
                }
            }
        }
    }
}
