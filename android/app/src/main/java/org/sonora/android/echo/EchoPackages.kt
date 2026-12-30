package org.sonora.android.echo

import android.content.Context
import android.content.pm.PackageManager
import android.content.SharedPreferences
import dalvik.system.InMemoryDexClassLoader
import dev.brahmkshatriya.echo.common.clients.ExtensionClient
import dev.brahmkshatriya.echo.common.settings.Settings
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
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
