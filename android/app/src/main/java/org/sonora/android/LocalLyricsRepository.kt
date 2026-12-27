package org.sonora.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Stores user-selected LRC document URIs per MediaStore track ID.
 *
 * Call [associate] with the result of ACTION_OPEN_DOCUMENT. The Storage Access
 * Framework grant is persisted so the document remains readable across restarts.
 * This deliberately does not infer a sibling path from a MediaStore audio URI.
 */
class LocalLyricsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /**
     * Associates a selected LRC document with a local track.
     *
     * [resultFlags] must be the flags from the document-picker result Intent.
     * Returns false when the provider does not permit a persistable read grant.
     */
    fun associate(trackId: Long, documentUri: Uri, resultFlags: Int): Boolean {
        require(trackId >= 0L) { "trackId must be non-negative" }
        val requiredFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        if (resultFlags and requiredFlags != requiredFlags) return false

        return try {
            appContext.contentResolver.takePersistableUriPermission(
                documentUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            val key = trackKey(trackId)
            val oldUri = preferences.getString(key, null)
            preferences.edit().putString(key, documentUri.toString()).apply()
            if (oldUri != null && oldUri != documentUri.toString()) {
                releaseGrantIfUnused(oldUri)
            }
            true
        } catch (_: SecurityException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }
    }

    /** Loads and parses a previously associated LRC document, or returns null. */
    suspend fun load(trackId: Long): List<TimedLyricLine>? = withContext(Dispatchers.IO) {
        val uriString = preferences.getString(trackKey(trackId), null) ?: return@withContext null
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
        val document = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_DOCUMENT_BYTES) { "LRC document exceeds size limit" }
                    output.write(buffer, 0, count)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }
        }.getOrNull() ?: return@withContext null

        LrcLyricsParser.parse(document).takeIf { it.isNotEmpty() }
    }

    /** Removes the association and releases its persisted read grant if unused. */
    fun remove(trackId: Long) {
        val key = trackKey(trackId)
        val oldUri = preferences.getString(key, null) ?: return
        preferences.edit().remove(key).apply()

        releaseGrantIfUnused(oldUri)
    }

    private fun releaseGrantIfUnused(uriString: String) {
        val stillReferenced = preferences.all.values.any { it == uriString }
        if (!stillReferenced) {
            runCatching {
                appContext.contentResolver.releasePersistableUriPermission(
                    Uri.parse(uriString),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    private fun trackKey(trackId: Long): String = "track_$trackId"

    private companion object {
        const val PREFERENCES_NAME = "sonora_local_lyrics"
        const val MAX_DOCUMENT_BYTES = 1_048_576
    }
}
