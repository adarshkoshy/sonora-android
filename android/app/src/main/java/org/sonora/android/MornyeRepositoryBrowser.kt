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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateMapOf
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
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import java.io.File

internal data class MornyeExtension(
    val id: String,
    val name: String,
    val version: String?,
    val description: String?,
    val category: String?,
    val downloadUrl: String?,
    val sha256: String?
)

internal data class MornyeVerifiedPackage(
    val name: String,
    val version: String,
    val permissions: MornyePermissionReview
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
    private const val MAX_PACKAGE_BYTES = 25L * 1_048_576
    private const val MAX_MANIFEST_BYTES = 65_536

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
                        downloadUrl = item.firstString("downloadUrl", "download_url"),
                        sha256 = item.firstString("sha256", "checksum")?.removePrefix("sha256:")?.lowercase()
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


    fun downloadAndVerify(extension: MornyeExtension, cacheDir: File): MornyeVerifiedPackage {
        val address = extension.downloadUrl ?: error("This extension has no package URL.")
        val expectedHash = extension.sha256 ?: error("This extension has no SHA-256 checksum; download is disabled.")
        require(expectedHash.matches(Regex("[a-f0-9]{64}"))) { "Invalid SHA-256 checksum in repository metadata." }
        val url = URL(address)
        require(url.protocol.equals("https", ignoreCase = true)) { "Package downloads must use HTTPS." }
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "Sonora-Android")
            setRequestProperty("Accept", "application/octet-stream, application/zip")
        }
        val bytes = try {
            val code = connection.responseCode
            require(code in 200..299) { "Package request failed (HTTP $code); redirects are not followed." }
            require(connection.contentLengthLong <= MAX_PACKAGE_BYTES) { "Package exceeds the 25 MB limit." }
            connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_PACKAGE_BYTES) { "Package exceeds the 25 MB limit." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
        val actualHash = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        require(actualHash == expectedHash) { "Package SHA-256 verification failed; file discarded." }
        val manifest = validateArchive(bytes, extension)
        val directory = File(cacheDir, "mornye-packages").apply { mkdirs() }
        File(directory, actualHash + ".zip").writeBytes(bytes)
        return manifest
    }

    private fun validateArchive(bytes: ByteArray, extension: MornyeExtension): MornyeVerifiedPackage {
        var manifest: JSONObject? = null
        var entries = 0
        var expandedBytes = 0L
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= 512) { "Package contains too many files." }
                val path = entry.name.replace('\\', '/')
                require(
                    !path.startsWith("/") &&
                        !Regex("^[A-Za-z]:").containsMatchIn(path) &&
                        path.split('/').none { it == ".." || it == "." }
                ) {
                    "Package contains an unsafe archive path."
                }
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var entryBytes = 0
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    expandedBytes += count
                    entryBytes += count
                    require(expandedBytes <= 100L * 1_048_576) { "Expanded package exceeds the 100 MB safety limit." }
                    if (path.substringAfterLast('/') == "manifest.json") {
                        require(entryBytes <= MAX_MANIFEST_BYTES) { "Extension manifest exceeds 64 KB." }
                        output.write(buffer, 0, count)
                    }
                }
                if (!entry.isDirectory && path.substringAfterLast('/') == "manifest.json") {
                    require(manifest == null) { "Package contains multiple manifests." }
                    manifest = JSONObject(output.toString("UTF-8"))
                }
                zip.closeEntry()
            }
        }
        val parsed = manifest ?: error("Package does not contain manifest.json.")
        val manifestId = parsed.optString("id")
            .ifBlank { parsed.optString("identifier") }
            .ifBlank { parsed.optString("name") }
        require(manifestId.isNotBlank()) { "Manifest is missing its extension identifier." }
        require(manifestId == extension.id) { "Manifest identifier does not match the registry entry." }
        val name = parsed.optString("displayName")
            .ifBlank { parsed.optString("name", extension.name) }
            .ifBlank { extension.name }
        val version = parsed.optString("version", extension.version ?: "").ifBlank { extension.version ?: "unknown" }
        return MornyeVerifiedPackage(name, version, MornyePermissionPolicy.parseManifest(parsed))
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
    var packageBusy by remember { mutableStateOf<String?>(null) }
    var packageStatus by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var reviewTarget by remember { mutableStateOf<Pair<MornyeExtension, MornyeVerifiedPackage>?>(null) }
    val pendingGrants = remember { mutableStateMapOf<String, Boolean>() }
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
            Text("Extension repositories", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text("Browse Mornye-compatible registries. Packages with published SHA-256 checksums can be downloaded and verified; execution is disabled.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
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
            notice?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp) }
            if (savedUrls.isEmpty()) Text("Add a Mornye repository to browse its extension catalog.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        items(repositories, key = { it.sourceUrl }) { repository ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(repository.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(
                                listOfNotNull(repository.version?.let { "v$it" }, repository.updatedAt?.let { "Updated $it" }).joinToString(" · ").ifBlank { repository.registryUrl },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                        IconButton(onClick = {
                            savedUrls.remove(repository.sourceUrl)
                            persist()
                            repositories.remove(repository)
                        }) { Icon(Icons.Rounded.DeleteOutline, "Remove repository", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Text("${repository.extensions.size} extensions", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                    repository.extensions.forEach { extension ->
                        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(extension.name, fontWeight = FontWeight.Medium)
                            Text(
                                listOfNotNull(extension.version?.let { "v$it" }, extension.category, extension.id).joinToString(" · "),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                            extension.description?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp) }
                            if (extension.downloadUrl != null) {
                                TextButton(enabled = extension.sha256 != null && packageBusy == null, onClick = {
                                    packageBusy = extension.id
                                    scope.launch {
                                        val result = runCatching { withContext(Dispatchers.IO) { MornyeRepositoryClient.downloadAndVerify(extension, context.cacheDir) } }
                                        result.onSuccess { verified ->
                                            packageStatus = packageStatus + (extension.id to "Verified ${verified.name} ${verified.version}; saved in app cache only. Not installed or executed.")
                                            reviewTarget = extension to verified
                                            pendingGrants.clear()
                                            verified.permissions.requests.forEach { request ->
                                                pendingGrants[request.id] = MornyePermissionPolicy.isGranted(context, extension.id, request.id)
                                            }
                                        }.onFailure {
                                            packageStatus = packageStatus + (extension.id to (it.message ?: "Package verification failed."))
                                        }
                                        packageBusy = null
                                    }
                                }) { Text(if (packageBusy == extension.id) "Verifying…" else if (extension.sha256 == null) "No checksum — blocked" else "Download & verify") }
                                packageStatus[extension.id]?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp) }
                            }
                        }
                    }
                    Text("Verified packages stay in app cache only. Extension execution is disabled.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                }
            }
        }
    }
    reviewTarget?.let { (extension, verified) ->
        AlertDialog(
            onDismissRequest = { reviewTarget = null; pendingGrants.clear() },
            title = { Text("Permissions — ${verified.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Review what this extension requests. Nothing runs in Sonora yet; these choices only save your future capability policy.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    if (verified.permissions.requests.isEmpty()) {
                        Text("This package declares no permissions.")
                    } else {
                        verified.permissions.requests.forEach { request ->
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(request.supportedCapability?.title ?: request.id, fontWeight = FontWeight.Medium)
                                        Text(
                                            (if (request.required) "Required · " else "Optional · ") +
                                                (request.description ?: request.supportedCapability?.description ?: "Not supported by Sonora; always denied."),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                    }
                                    if (request.supportedCapability != null) {
                                        Checkbox(
                                            checked = pendingGrants[request.id] == true,
                                            onCheckedChange = { pendingGrants[request.id] = it }
                                        )
                                    } else {
                                        Text("Blocked", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    verified.permissions.requests.forEach { request ->
                        if (request.supportedCapability != null) {
                            MornyePermissionPolicy.setGranted(
                                context, extension.id, request.id, pendingGrants[request.id] == true
                            )
                            if (request.id == MornyeCapability.NETWORK_REQUEST.permissionId) {
                                MornyePermissionPolicy.setNetworkHosts(context, extension.id, request.allowedHosts)
                            }
                        }
                    }
                    reviewTarget = null
                    pendingGrants.clear()
                }) { Text("Save permissions") }
            },
            dismissButton = {
                TextButton(onClick = { reviewTarget = null; pendingGrants.clear() }) { Text("Cancel") }
            }
        )
    }
}
