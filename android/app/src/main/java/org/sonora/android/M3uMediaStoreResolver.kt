package org.sonora.android

import android.content.Context
import android.provider.MediaStore
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class M3uResolution(
    val matchedTrackIds: List<Long>,
    val unmatchedLocations: List<String>,
    val ambiguousLocations: List<String>
)

/**
 * Resolves M3U locations only against files already indexed in Android MediaStore.
 * It never opens playlist-provided paths or performs network requests.
 */
class M3uMediaStoreResolver(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    suspend fun resolve(entries: List<M3uEntry>): M3uResolution = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(MediaStore.Audio.Media.RELATIVE_PATH)
            add(MediaStore.Audio.Media.DATA)
        }.toTypedArray()
        val indexed = mutableMapOf<String, MutableList<Long>>()
        resolver.query(
            collection,
            projection,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            null
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val relativeColumn = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            val dataColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val displayName = cursor.getString(nameColumn).orEmpty()
                if (displayName.isBlank()) continue
                val relativePath = if (relativeColumn >= 0) cursor.getString(relativeColumn).orEmpty() else ""
                val dataPath = if (dataColumn >= 0) cursor.getString(dataColumn).orEmpty() else ""
                add(indexed, displayName, id)
                if (relativePath.isNotBlank()) add(indexed, relativePath + displayName, id)
                if (dataPath.isNotBlank()) add(indexed, dataPath, id)
            }
        }

        // Only inspect paths with the same filename when a relative path needs suffix matching.
        val byName = indexed.entries.groupBy { it.key.substringAfterLast('/') }
        val matched = linkedSetOf<Long>()
        val unmatched = mutableListOf<String>()
        val ambiguous = mutableListOf<String>()
        entries.forEach { entry ->
            val key = M3uLocation.key(entry.location)
            if (key == null) {
                unmatched += entry.location
                return@forEach
            }
            val candidates = indexed[key].orEmpty().distinct().ifEmpty {
                byName[key.substringAfterLast('/')].orEmpty()
                    .filter { (indexedPath, _) -> indexedPath.endsWith("/$key") }
                    .flatMap { it.value }
                    .distinct()
            }
            when (candidates.size) {
                0 -> unmatched += entry.location
                1 -> matched += candidates.single()
                else -> ambiguous += entry.location
            }
        }
        M3uResolution(matched.toList(), unmatched, ambiguous)
    }

    suspend fun exportEntries(trackIds: Set<Long>, tracks: List<AudioTrack>): List<M3uEntry> =
        withContext(Dispatchers.IO) {
            if (trackIds.isEmpty()) return@withContext emptyList()
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            val projection = buildList {
                add(MediaStore.Audio.Media._ID)
                add(MediaStore.Audio.Media.DISPLAY_NAME)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.DATA)
            }.toTypedArray()
            val paths = mutableMapOf<Long, String>()
            resolver.query(
                collection,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                null
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val relativeColumn = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                val dataColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    if (id !in trackIds) continue
                    val name = cursor.getString(nameColumn).orEmpty()
                    val relative = if (relativeColumn >= 0) cursor.getString(relativeColumn).orEmpty() else ""
                    val data = if (dataColumn >= 0) cursor.getString(dataColumn).orEmpty() else ""
                    val path = if (relative.isNotBlank()) relative + name else data
                    if (path.isNotBlank()) paths[id] = path
                }
            }
            tracks.asSequence().filter { it.id in trackIds }.mapNotNull { track ->
                paths[track.id]?.let { path ->
                    M3uEntry(path, track.title, (track.durationMs / 1000L).coerceAtLeast(0L))
                }
            }.toList()
        }

    private fun add(index: MutableMap<String, MutableList<Long>>, path: String, id: Long) {
        val key = M3uLocation.key(path) ?: return
        index.getOrPut(key) { mutableListOf() }.add(id)
    }

}

internal object M3uLocation {
    fun key(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        val path = when {
            trimmed.startsWith("https://", true) || trimmed.startsWith("http://", true) -> return null
            trimmed.startsWith("file://", true) -> runCatching { java.net.URI(trimmed).path }.getOrNull() ?: return null
            trimmed.contains("://") -> return null
            else -> trimmed
        }
        return path.replace('\\', '/')
            .split('/')
            .filter { it.isNotBlank() && it != "." }
            .joinToString("/") { it.lowercase() }
            .takeIf { it.isNotBlank() }
    }
}
