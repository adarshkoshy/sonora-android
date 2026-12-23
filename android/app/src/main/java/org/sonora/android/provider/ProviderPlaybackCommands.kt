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
        val json = JSONArray().apply {
            entries.forEach { entry ->
                require(entry.accountId.isNotBlank() && entry.songId.isNotBlank())
                requireFieldSize("accountId", entry.accountId, MAX_ACCOUNT_ID_BYTES)
                requireFieldSize("songId", entry.songId, MAX_SONG_ID_BYTES)
                requireFieldSize("title", entry.title, MAX_TITLE_BYTES)
                requireFieldSize("artist", entry.artist.orEmpty(), MAX_ARTIST_BYTES)
                requireFieldSize("album", entry.album.orEmpty(), MAX_ALBUM_BYTES)
                requireFieldSize("coverArtId", entry.coverArtId.orEmpty(), MAX_COVER_ART_ID_BYTES)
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
        requireUtf8Size("Provider queue payload", json, MAX_QUEUE_JSON_BYTES)
        return json
    }

    fun decode(json: String): List<QueueEntry> {
        // Check the raw input before JSONArray allocates/parses its object graph.
        requireUtf8Size("Provider queue payload", json, MAX_QUEUE_JSON_BYTES)
        val array = JSONArray(json)
        require(array.length() in 1..MAX_QUEUE_SIZE) { "Invalid provider queue size" }
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val account = item.getString("account")
                val song = item.getString("song")
                val title = item.optString("title").takeIf(String::isNotBlank) ?: "Unknown title"
                val artist = item.optString("artist").takeIf(String::isNotBlank)
                val album = item.optString("album").takeIf(String::isNotBlank)
                val coverArt = item.optString("coverArt").takeIf(String::isNotBlank)
                require(account.isNotBlank() && song.isNotBlank())
                requireFieldSize("accountId", account, MAX_ACCOUNT_ID_BYTES)
                requireFieldSize("songId", song, MAX_SONG_ID_BYTES)
                requireFieldSize("title", title, MAX_TITLE_BYTES)
                requireFieldSize("artist", artist.orEmpty(), MAX_ARTIST_BYTES)
                requireFieldSize("album", album.orEmpty(), MAX_ALBUM_BYTES)
                requireFieldSize("coverArtId", coverArt.orEmpty(), MAX_COVER_ART_ID_BYTES)
                add(QueueEntry(account, song, title, artist, album, coverArt))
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

    private fun requireFieldSize(name: String, value: String, maxBytes: Int) {
        require(value.length <= maxBytes && value.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            "Provider queue $name is too large"
        }
    }

    private fun requireUtf8Size(name: String, value: String, maxBytes: Int) {
        require(value.length <= maxBytes && value.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            "$name exceeds $maxBytes UTF-8 bytes"
        }
    }

    const val MAX_QUEUE_SIZE = 500
    const val MAX_QUEUE_JSON_BYTES = 128 * 1024
    const val MAX_ACCOUNT_ID_BYTES = 512
    const val MAX_SONG_ID_BYTES = 512
    const val MAX_TITLE_BYTES = 4096
    const val MAX_ARTIST_BYTES = 2048
    const val MAX_ALBUM_BYTES = 2048
    const val MAX_COVER_ART_ID_BYTES = 512
}
