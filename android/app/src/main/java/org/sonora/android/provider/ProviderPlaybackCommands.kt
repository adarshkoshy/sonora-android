package org.sonora.android.provider

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONObject

/**
 * Credential-free MediaSession bridge for queuing Navidrome tracks.
 * Only opaque account/song identifiers and display metadata cross the controller boundary.
 */
object ProviderPlaybackCommands {
    const val PLAY_QUEUE = "org.sonora.android.provider.PLAY_QUEUE"
    const val KEY_QUEUE_JSON = "queue_json"
    const val KEY_START_INDEX = "start_index"

    data class QueueEntry(
        val accountId: String,
        val songId: String,
        val title: String,
        val artist: String?,
        val album: String?,
        val coverArtId: String?
    )

    fun fromSongs(songs: List<ProviderSongHit>): List<QueueEntry> = songs.map { hit ->
        QueueEntry(
            accountId = hit.accountId,
            songId = hit.song.id,
            title = hit.song.title,
            artist = hit.song.artist,
            album = hit.song.album,
            coverArtId = hit.song.coverArtId
        )
    }

    fun encode(entries: List<QueueEntry>): String {
        require(entries.isNotEmpty()) { "Provider queue cannot be empty" }
        require(entries.size <= MAX_QUEUE_SIZE) { "Provider queue is too large" }
        return JSONArray().apply {
            entries.forEach { entry ->
                require(entry.accountId.isNotBlank() && entry.songId.isNotBlank())
                put(JSONObject().apply {
                    put("account", entry.accountId)
                    put("song", entry.songId)
                    put("title", entry.title)
                    put("artist", entry.artist.orEmpty())
                    put("album", entry.album.orEmpty())
                    put("coverArt", entry.coverArtId.orEmpty())
                })
            }
        }.toString()
    }

    fun decode(json: String): List<QueueEntry> {
        val array = JSONArray(json)
        require(array.length() in 1..MAX_QUEUE_SIZE) { "Invalid provider queue size" }
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val account = item.getString("account")
                val song = item.getString("song")
                require(account.isNotBlank() && song.isNotBlank())
                add(QueueEntry(
                    accountId = account,
                    songId = song,
                    title = item.optString("title").takeIf(String::isNotBlank) ?: "Unknown title",
                    artist = item.optString("artist").takeIf(String::isNotBlank),
                    album = item.optString("album").takeIf(String::isNotBlank),
                    coverArtId = item.optString("coverArt").takeIf(String::isNotBlank)
                ))
            }
        }
    }

    fun mediaItems(entries: List<QueueEntry>): List<MediaItem> = entries.map { entry ->
        val uri = ProviderStreamRequestFactory.opaqueUri(entry.accountId, entry.songId)
        MediaItem.Builder()
            .setMediaId("navidrome:song:${entry.accountId.length}:${entry.accountId}:${entry.songId}")
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder()
                .setTitle(entry.title)
                .setDisplayTitle(entry.title)
                .setArtist(entry.artist)
                .setAlbumTitle(entry.album)
                .build())
            .build()
    }

    fun send(
        controller: MediaController,
        songs: List<ProviderSongHit>,
        startIndex: Int = 0
    ): ListenableFuture<SessionResult> {
        val entries = fromSongs(songs)
        require(startIndex in entries.indices)
        val args = Bundle().apply {
            putString(KEY_QUEUE_JSON, encode(entries))
            putInt(KEY_START_INDEX, startIndex)
        }
        return controller.sendCustomCommand(SessionCommand(PLAY_QUEUE, Bundle.EMPTY), args)
    }

    const val MAX_QUEUE_SIZE = 500
}
