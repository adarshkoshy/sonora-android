package org.sonora.android.echo

import android.content.Context
import android.content.SharedPreferences
import dalvik.system.InMemoryDexClassLoader
import dev.brahmkshatriya.echo.common.clients.ExtensionClient
import dev.brahmkshatriya.echo.common.settings.Settings
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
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
            while (checkNotNull(zip.nextEntry).name != "classes.dex") zip.closeEntry()
            zip.readBytes()
        }
        val loader = InMemoryDexClassLoader(ByteBuffer.wrap(dex), ExtensionClient::class.java.classLoader!!)
        val instance = loader.loadClass("dev.brahmkshatriya.echo.extension.TestExtension")
            .asSubclass(ExtensionClient::class.java).getDeclaredConstructor().newInstance()
        instance.setSettings(ExtensionSettings(context.getSharedPreferences("echo_$id", Context.MODE_PRIVATE)))
        return instance
    }

    companion object {
        private fun readPackage(input: InputStream): ByteArray {
            val bytes = ByteArray(512 * 1024)
            var count = 0
            while (count < bytes.size) {
                val read = input.read(bytes, count, bytes.size - count)
                if (read == -1) return bytes.copyOf(count)
                count += read
            }
            error("Package too large")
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
