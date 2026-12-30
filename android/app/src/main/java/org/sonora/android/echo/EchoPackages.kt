package org.sonora.android.echo

import android.content.Context
import android.content.pm.PackageManager
import android.content.SharedPreferences
import dalvik.system.InMemoryDexClassLoader
import dev.brahmkshatriya.echo.common.clients.ExtensionClient
import dev.brahmkshatriya.echo.common.settings.Settings
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

// Software releases are pinned by content, never by the name or manifest supplied by the picker.
// A separate process protects playback from crashes but still shares our UID and permissions.
internal enum class EchoPackage(
    val id: String, val label: String, val repo: String, val revision: String, val digest: String
) {
    RADIO("radio_browser", "Radio Browser", "radiobrowser", "41b125b",
        "285ad495ce358a0776bc1844f5883fb56f76ed1455f40019b3aa42ca813e7e2b"),
    TUNE("tunein", "TuneIn", "tunein", "1dfc47c",
        "166de0de038ee7923c00068adfb4bfab0f0528ba73ddb287b45c7d99ea3f7fa8");

    val url get() = "https://github.com/m-tki/echo-$repo-extension/releases/download/v$revision/$id-$revision.eapk"
    fun file(context: Context) = File(context.noBackupFilesDir, "echo/$digest.eapk")

    fun download(context: Context) {
        val request = Request.Builder().url(url).build()
        OkHttpClient.Builder().followSslRedirects(false).build().newCall(request).execute().use {
            check(it.isSuccessful)
            install(context, it.body.byteStream(), this)
        }
    }

    fun load(context: Context): ExtensionClient {
        val bytes = file(context).inputStream().use { readPackage(it) }
        require(identify(bytes) == this)
        val dex = ZipInputStream(bytes.inputStream()).use { zip ->
            var found: ByteArray? = null
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && entry.name == "classes.dex") {
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_DEX_BYTES) { "Echo extension DEX exceeds the size limit" }
                        output.write(buffer, 0, count)
                    }
                    found = output.toByteArray()
                    break
                }
                zip.closeEntry()
            }
            requireNotNull(found) { "Echo package does not contain classes.dex" }
        }
        // Echo's contract stores the implementation class, stable extension ID and type
        // in the APK manifest. Never assume every third-party extension uses TestExtension.
        val manifest = readManifest(context, bytes)
        require(manifest.id == id) { "Echo manifest ID does not match the selected extension" }
        require(manifest.music) { "Echo package does not declare the music extension feature" }
        val loader = InMemoryDexClassLoader(ByteBuffer.wrap(dex), ExtensionClient::class.java.classLoader!!)
        val instance = loader.loadClass(manifest.className)
            .asSubclass(ExtensionClient::class.java).getDeclaredConstructor().newInstance()
        instance.setSettings(ExtensionSettings(context.getSharedPreferences("echo_$id", Context.MODE_PRIVATE)))
        return instance
    }

    companion object {
        private const val MAX_PACKAGE_BYTES = 100 * 1024 * 1024
        private const val MAX_DEX_BYTES = 64 * 1024 * 1024

        /** Read the complete package or reject it; never silently truncate a valid archive. */
        private fun readPackage(input: InputStream): ByteArray {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                require(total <= MAX_PACKAGE_BYTES) { "Echo package exceeds the 100 MiB limit" }
                output.write(buffer, 0, read)
            }
            require(total > 0) { "Echo package is empty" }
            return output.toByteArray()
        }

        private data class EchoManifest(val id: String, val className: String, val music: Boolean)

        /** Parse Android's binary APK manifest through PackageManager; the .eapk suffix is irrelevant. */
        @Suppress("DEPRECATION")
        private fun readManifest(context: Context, bytes: ByteArray): EchoManifest {
            val directory = File(context.cacheDir, "echo-manifest")
            check(directory.exists() || directory.mkdirs()) { "Cannot create Echo manifest staging directory" }
            val apk = File.createTempFile("extension-", ".apk", directory)
            try {
                apk.writeBytes(bytes)
                val info = context.packageManager.getPackageArchiveInfo(
                    apk.absolutePath,
                    PackageManager.GET_META_DATA
                ) ?: throw IllegalArgumentException("Echo package has an invalid Android manifest")
                val metadata = info.applicationInfo?.metaData
                    ?: throw IllegalArgumentException("Echo manifest is missing application metadata")
                val id = metadata.getString("id")
                    ?: throw IllegalArgumentException("Echo manifest is missing the id metadata")
                val className = metadata.getString("class")
                    ?: throw IllegalArgumentException("Echo manifest is missing the class metadata")
                require(id.matches(Regex("[A-Za-z0-9_.-]{1,128}"))) { "Echo manifest ID is invalid" }
                require(className.matches(Regex("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+"))) {
                    "Echo manifest class name is invalid"
                }
                val music = info.reqFeatures.orEmpty().any { it.name == "dev.brahmkshatriya.echo.music" }
                return EchoManifest(id, className, music)
            } finally {
                apk.delete()
            }
        }

        private fun identify(bytes: ByteArray): EchoPackage {
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            return requireNotNull(entries.singleOrNull { it.digest == hash })
        }

        fun install(context: Context, input: InputStream, expected: EchoPackage? = null): EchoPackage {
            val bytes = readPackage(input)
            val provider = identify(bytes)
            require(expected == null || provider == expected)
            val target = provider.file(context)
            target.parentFile!!.mkdirs()
            val temp = File.createTempFile("import", ".part", target.parentFile)
            try {
                temp.writeBytes(bytes)
                check(temp.renameTo(target))
            } finally {
                temp.delete()
            }
            return provider
        }
    }
}

internal data class EchoInstalledPackage(
    val id: String,
    val label: String,
    val digest: String,
    val file: File,
    val installedAt: Long,
    val pinned: EchoPackage? = null,
) {
    fun load(context: Context): ExtensionClient =
        pinned?.load(context) ?: EchoDynamicPackages.load(context, this)
}

/**
 * Verified catalog-installed Echo music packages. A .eapk is an APK archive;
 * it is never trusted by suffix or catalog name alone. The release digest,
 * APK manifest identity, supported Echo feature and declared DEX class must
 * all agree before the extension is loaded.
 */
internal object EchoDynamicPackages {
    private const val MAX_PACKAGE_BYTES = 100 * 1024 * 1024
    private val idPattern = Regex("[A-Za-z0-9_.-]{1,128}")
    private val classPattern = Regex("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+")

    fun installFromRelease(
        context: Context,
        asset: org.sonora.android.EchoReleaseAsset,
        expectedId: String,
        label: String,
        releaseEndpoint: String,
    ): EchoInstalledPackage {
        require(org.sonora.android.isSupportedEchoReleaseEndpoint(releaseEndpoint)) {
            "Echo release metadata endpoint is invalid"
        }
        val endpoint = releaseEndpoint.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Echo release metadata URL is invalid")
        val owner = endpoint.pathSegments.getOrNull(1)
            ?: throw IllegalArgumentException("Echo release owner is missing")
        val repository = endpoint.pathSegments.getOrNull(2)
            ?: throw IllegalArgumentException("Echo release repository is missing")
        val assetUrl = asset.downloadUrl.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Echo release asset URL is invalid")
        val expectedSegments = listOf(owner, repository, "releases", "download", asset.tag, asset.name)
        require(assetUrl.isHttps && assetUrl.host == "github.com" &&
            assetUrl.username.isEmpty() && assetUrl.password.isEmpty() && assetUrl.port == 443 &&
            assetUrl.query == null && assetUrl.fragment == null &&
            assetUrl.pathSegments == expectedSegments) {
            "Echo release asset does not belong to the selected catalog repository and tag"
        }
        require(asset.isDigestPinned) { "Echo release has no published SHA-256 digest" }
        require(asset.sizeBytes in 1L..MAX_PACKAGE_BYTES.toLong()) { "Echo package size is invalid" }
        val initial = asset.downloadUrl.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Echo release URL is invalid")
        require(initial.isHttps && initial.host == "github.com" &&
            initial.username.isEmpty() && initial.password.isEmpty() && initial.port == 443 &&
            initial.query == null && initial.fragment == null) {
            "Echo release must come from a HTTPS GitHub release asset"
        }

        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        var url = initial
        repeat(4) { hop ->
            val request = Request.Builder().url(url).header("Accept", "application/octet-stream").build()
            client.newCall(request).execute().use { response ->
                if (response.code in 300..399) {
                    require(hop < 3) { "Echo release redirected too many times" }
                    val location = response.header("Location")
                        ?: throw IllegalArgumentException("Echo release redirect has no location")
                    val redirected = url.resolve(location)
                        ?: throw IllegalArgumentException("Echo release redirect URL is invalid")
                    require(redirected.isHttps && redirected.username.isEmpty() &&
                        redirected.password.isEmpty() && redirected.port == 443 &&
                        redirected.host in setOf(
                            "github.com",
                            "release-assets.githubusercontent.com",
                            "objects.githubusercontent.com",
                        )) { "Echo release redirected to an untrusted host" }
                    url = redirected
                    return@repeat
                }
                require(response.isSuccessful) { "Echo package download failed (HTTP ${response.code})" }
                val body = response.body ?: throw IllegalArgumentException("Echo release has an empty body")
                return install(context, body.byteStream(), expectedId, label, asset.sha256, asset.sizeBytes)
            }
        }
        throw IllegalArgumentException("Echo package download did not complete")
    }

    fun install(
        context: Context,
        input: InputStream,
        expectedId: String,
        label: String,
        expectedSha256: String,
        expectedSize: Long,
    ): EchoInstalledPackage {
        require(expectedId.matches(idPattern)) { "Echo catalog extension ID is invalid" }
        require(EchoPackage.entries.none { it.id == expectedId }) {
            "Echo catalog ID conflicts with a pinned extension"
        }
        require(label.isNotBlank() && label.length <= 160) { "Echo extension label is invalid" }
        val digestExpected = expectedSha256.lowercase().removePrefix("sha256:")
        require(digestExpected.matches(Regex("[0-9a-f]{64}"))) {
            "Echo release is missing a valid SHA-256 digest"
        }
        require(expectedSize in 1L..MAX_PACKAGE_BYTES.toLong()) { "Echo package size is invalid" }

        val root = File(context.noBackupFilesDir, "echo/catalog").apply {
            check(exists() || mkdirs()) { "Cannot create Echo package directory" }
        }
        val staging = File(root, ".staging-${UUID.randomUUID()}").apply {
            check(mkdirs()) { "Cannot create Echo package staging directory" }
        }
        try {
            val apk = File(staging, "extension.apk")
            val md = MessageDigest.getInstance("SHA-256")
            var total = 0L
            input.use { source ->
                apk.outputStream().buffered().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_PACKAGE_BYTES) { "Echo package exceeds the 100 MiB limit" }
                        md.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                    output.flush()
                }
            }
            require(total == expectedSize) { "Echo package size does not match release metadata" }
            val digest = md.digest().joinToString("") { "%02x".format(it) }
            require(digest == digestExpected) { "Echo package SHA-256 checksum mismatch" }
            val manifest = readManifest(context, apk)
            require(manifest.id == expectedId) { "Echo APK manifest ID does not match the selected catalog entry" }
            require(manifest.music) { "Echo package does not declare the music extension feature" }

            val installedAt = System.currentTimeMillis()
            val metadata = org.json.JSONObject()
                .put("id", expectedId)
                .put("label", label)
                .put("digest", digest)
                .put("installed_at", installedAt)
            File(staging, "metadata.json").writeText(metadata.toString(), Charsets.UTF_8)

            val target = File(root, expectedId)
            val backup = File(root, ".backup-${expectedId}-${UUID.randomUUID()}")
            if (target.exists()) {
                check(target.renameTo(backup)) { "Could not stage previous Echo extension version" }
            }
            if (!staging.renameTo(target)) {
                if (backup.exists()) backup.renameTo(target)
                throw IllegalStateException("Could not publish verified Echo extension")
            }
            backup.deleteRecursively()
            return EchoInstalledPackage(
                expectedId,
                label,
                digest,
                File(target, "extension.apk"),
                installedAt,
            )
        } catch (error: Exception) {
            staging.deleteRecursively()
            throw error
        }
    }

    fun installed(context: Context): List<EchoInstalledPackage> {
        val root = File(context.noBackupFilesDir, "echo/catalog")
        val entries = root.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") }
            .mapNotNull { directory ->
                runCatching {
                    val metadataFile = File(directory, "metadata.json")
                    val metadata = org.json.JSONObject(metadataFile.readText(Charsets.UTF_8))
                    val id = metadata.getString("id")
                    val label = metadata.getString("label")
                    val digest = metadata.getString("digest").lowercase()
                    val installedAt = metadata.optLong("installed_at")
                    val apk = File(directory, "extension.apk")
                    require(id.matches(idPattern) && id == directory.name)
                    require(digest.matches(Regex("[0-9a-f]{64}")) && apk.isFile)
                    EchoInstalledPackage(id, label, digest, apk, installedAt)
                }.getOrNull()
            }
            .sortedByDescending { it.installedAt }
        return entries.distinctBy { it.id }
    }

    fun load(context: Context, pkg: EchoInstalledPackage): ExtensionClient {
        val bytesDigest = pkg.file.inputStream().use { input ->
            val md = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_PACKAGE_BYTES) { "Echo package exceeds the 100 MiB limit" }
                md.update(buffer, 0, count)
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        require(bytesDigest == pkg.digest) { "Installed Echo package checksum mismatch" }
        val manifest = readManifest(context, pkg.file)
        require(manifest.id == pkg.id && manifest.music) { "Installed Echo package identity changed" }
        val optimized = File(context.codeCacheDir, "echo-dex/${pkg.id}").apply {
            check(exists() || mkdirs()) { "Could not create Echo DEX optimization directory" }
        }
        val loader = dalvik.system.DexClassLoader(
            pkg.file.absolutePath,
            optimized.absolutePath,
            null,
            ExtensionClient::class.java.classLoader,
        )
        val type = loader.loadClass(manifest.className)
            .asSubclass(ExtensionClient::class.java)
        require(type.classLoader === loader) { "Echo class did not originate from the verified extension APK" }
        val instance = type.getDeclaredConstructor().newInstance()
        instance.setSettings(ExtensionSettings(context.getSharedPreferences("echo_${pkg.id}", Context.MODE_PRIVATE)))
        return instance
    }

    private data class EchoManifest(val id: String, val className: String, val music: Boolean)

    @Suppress("DEPRECATION")
    private fun readManifest(context: Context, file: File): EchoManifest {
        val info = context.packageManager.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.GET_META_DATA,
        ) ?: throw IllegalArgumentException("Echo package has an invalid Android manifest")
        val metadata = info.applicationInfo?.metaData
            ?: throw IllegalArgumentException("Echo manifest is missing application metadata")
        val id = metadata.getString("id")
            ?: throw IllegalArgumentException("Echo manifest is missing the id metadata")
        val className = metadata.getString("class")
            ?: throw IllegalArgumentException("Echo manifest is missing the class metadata")
        require(id.matches(idPattern)) { "Echo manifest ID is invalid" }
        require(className.matches(classPattern)) { "Echo manifest class name is invalid" }
        require(!className.startsWith("java.") && !className.startsWith("android.") &&
            !className.startsWith("dev.brahmkshatriya.echo.common.")) {
            "Echo extension class uses a reserved package"
        }
        val features = info.reqFeatures.orEmpty().mapNotNull { it.name }.toSet()
        require(features.contains("dev.brahmkshatriya.echo.music")) {
            "Echo package does not declare the music extension feature"
        }
        return EchoManifest(id, className, true)
    }
}

private class ExtensionSettings(private val prefs: SharedPreferences) : Settings {
    override fun getString(key: String) = prefs.getString(key, null)
    override fun getStringSet(key: String) = prefs.getStringSet(key, null)?.toSet()
    override fun getInt(key: String) = if (prefs.contains(key)) prefs.getInt(key, 0) else null
    override fun getBoolean(key: String) = if (prefs.contains(key)) prefs.getBoolean(key, false) else null
    override fun putString(key: String, value: String?) = prefs.edit().putString(key, value).apply()
    override fun putStringSet(key: String, value: Set<String>?) = prefs.edit().putStringSet(key, value).apply()
    override fun putInt(key: String, value: Int?) {
        if (value == null) prefs.edit().remove(key).apply() else prefs.edit().putInt(key, value).apply()
    }
    override fun putBoolean(key: String, value: Boolean?) {
        if (value == null) prefs.edit().remove(key).apply() else prefs.edit().putBoolean(key, value).apply()
    }
}
