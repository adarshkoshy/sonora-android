package org.sonora.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads user-selected LRC documents through Storage Access Framework.
 *
 * The UI should launch ACTION_OPEN_DOCUMENT with type text/plain and persist
 * read permission from the returned intent before calling rememberSidecar().
 * This avoids guessing filesystem paths or relying on broad storage access.
 */
class SidecarLyricsRepository(
    context: Context,
    private val maxFileBytes: Int = DEFAULT_MAX_FILE_BYTES
) : LyricsRepository {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    init {
        require(maxFileBytes in 1..MAX_ALLOWED_FILE_BYTES)
    }

    fun rememberSidecar(trackId: Long, uri: Uri, grantFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION) {
        require(trackId >= 0L)
        require(uri.scheme == "content") { "Lyrics must be selected from a content provider" }
        val readGrant = grantFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION
        require(readGrant != 0) { "A persisted read permission is required" }
        appContext.contentResolver.takePersistableUriPermission(uri, readGrant)
        check(preferences.edit().putString(trackKey(trackId), uri.toString()).commit())
    }

    fun forgetSidecar(trackId: Long) {
        val stored = preferences.getString(trackKey(trackId), null) ?: return
        preferences.edit().remove(trackKey(trackId)).commit()
        runCatching {
            appContext.contentResolver.releasePersistableUriPermission(
                Uri.parse(stored),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    override suspend fun getLyrics(track: AudioTrack): LyricsDocument? = withContext(Dispatchers.IO) {
        val rawUri = synchronized(preferences) {
            preferences.getString(trackKey(track.id), null)
        } ?: return@withContext null
        val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return@withContext null

        val content = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBounded(maxFileBytes)
                    ?: return@use null
                bytes.toString(Charsets.UTF_8)
            }
        }.getOrNull() ?: return@withContext null

        LrcParser.parse(content, LyricsSource.SIDECAR_LRC)
    }

    private fun java.io.InputStream.readBounded(limit: Int): ByteArray? {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            if (output.size() + count > limit) return null
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun trackKey(trackId: Long) = "track_$trackId"

    private companion object {
        const val PREFERENCES = "sonora_sidecar_lyrics"
        const val DEFAULT_MAX_FILE_BYTES = 512 * 1024
        const val MAX_ALLOWED_FILE_BYTES = 2 * 1024 * 1024
    }
}
