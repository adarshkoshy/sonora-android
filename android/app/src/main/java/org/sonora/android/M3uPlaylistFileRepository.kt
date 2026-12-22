package org.sonora.android

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** SAF-based bounded reader/writer for user-selected .m3u and .m3u8 documents. */
class M3uPlaylistFileRepository(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    suspend fun import(uri: Uri): List<M3uEntry>? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = resolver.openInputStream(uri)?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= M3uPlaylistCodec.MAX_DOCUMENT_CHARS) {
                        "Playlist exceeds the 1 MiB text limit"
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: return@withContext null
            M3uPlaylistCodec.parse(bytes.toString(Charsets.UTF_8.name()))
        }.getOrNull()
    }

    suspend fun export(uri: Uri, entries: List<M3uEntry>): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val document = M3uPlaylistCodec.serialize(entries)
            resolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
                it.write(document)
            } ?: return@withContext false
            true
        }.getOrDefault(false)
    }
}
