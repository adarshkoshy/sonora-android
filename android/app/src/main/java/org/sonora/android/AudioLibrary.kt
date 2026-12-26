package org.sonora.android

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AudioLibrary {
    suspend fun load(context: Context): List<AudioTrack> = withContext(Dispatchers.IO) {
        val volume = MediaStore.VOLUME_EXTERNAL
        val collection = MediaStore.Audio.Media.getContentUri(volume)
        val albums = android.net.Uri.parse("content://media/$volume/audio/albumart")
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DATE_ADDED
        ) + if (android.os.Build.VERSION.SDK_INT >= 30) arrayOf("genre") else emptyArray()
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0"
        val tracks = mutableListOf<AudioTrack>()

        // Permission can be revoked while the app is running or between the
        // permission check and this query. Treat that race as an empty library
        // instead of letting a SecurityException crash the refresh coroutine.
        try {
            context.contentResolver.query(
                collection, projection, selection, null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

                val genre = cursor.getColumnIndex("genre")
                val folder = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
                val added = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    tracks += AudioTrack(
                        id = id,
                        title = cursor.getString(titleColumn) ?: "Unknown title",
                        artist = cursor.getString(artistColumn) ?: "Unknown artist",
                        album = cursor.getString(albumColumn) ?: "Unknown album",
                        uri = ContentUris.withAppendedId(collection, id),
                        artworkUri = ContentUris.withAppendedId(albums, cursor.getLong(albumIdColumn)),
                        durationMs = cursor.getLong(durationColumn),
                        folder = cursor.getString(folder).orEmpty().trimEnd('/'),
                        added = cursor.getLong(added),
                        genre = if (genre >= 0) cursor.getString(genre).orEmpty() else ""
                    )
                }
            }
        } catch (_: SecurityException) {
            tracks.clear()
        }
        tracks
    }
}
