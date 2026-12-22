package org.sonora.android

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import org.sonora.android.echo.EchoMedia3SourceFactory
import org.sonora.android.echo.EchoRemoteTrack
import org.sonora.android.echo.EchoStreamCandidate
import org.json.JSONArray
import org.json.JSONObject

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private var echoSourceFactory: EchoMedia3SourceFactory? = null
    private val handler = Handler(Looper.getMainLooper())

    private val savePlaybackState = object : Runnable {
        override fun run() {
            player?.let(::persistPlayerState)
            handler.postDelayed(this, SAVE_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = exoPlayer
        echoSourceFactory = EchoMedia3SourceFactory(this)

        restorePlayerState(exoPlayer)
        exoPlayer.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                persistPlayerState(player as ExoPlayer)
            }

            override fun onPlayerError(error: PlaybackException) {
                // Keep the queue recoverable, but don't persist an auto-resume request
                // for a source/decoder failure that would immediately fail again on restart.
                exoPlayer.playWhenReady = false
                persistPlayerState(exoPlayer)
            }
        })

        mediaSession = MediaSession.Builder(this, exoPlayer).build()
        handler.postDelayed(savePlaybackState, SAVE_INTERVAL_MS)
    }

    /** Starts a validated Echo source without putting provider credentials in player-wide headers. */
    fun playEchoSource(track: EchoRemoteTrack, candidate: EchoStreamCandidate) {
        val exoPlayer = checkNotNull(player) { "Playback service is not ready" }
        val mediaSource = checkNotNull(echoSourceFactory) { "Echo source factory is not ready" }
            .create(track, candidate)
        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        player?.let(::persistPlayerState)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(savePlaybackState)
        player?.let { exoPlayer ->
            persistPlayerState(exoPlayer)
            exoPlayer.release()
        }
        mediaSession?.release()
        player = null
        mediaSession = null
        super.onDestroy()
    }

    private fun persistPlayerState(exoPlayer: ExoPlayer) {
        val preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
        // Echo URLs may contain short-lived tokens, and request headers must never be persisted.
        // Until a credential-vault-backed remote queue is implemented, skip persistence entirely
        // for queues containing remote provider items rather than saving incomplete/unplayable state.
        if ((0 until exoPlayer.mediaItemCount).any { exoPlayer.getMediaItemAt(it).mediaId.startsWith("echo:") }) {
            preferences.edit().remove(STATE_KEY).apply()
            return
        }
        if (exoPlayer.mediaItemCount == 0) {
            preferences.edit().remove(STATE_KEY).apply()
            return
        }

        val items = JSONArray()
        for (index in 0 until exoPlayer.mediaItemCount) {
            val item = exoPlayer.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            items.put(JSONObject().apply {
                put("id", item.mediaId)
                put("uri", item.localConfiguration?.uri?.toString().orEmpty())
                put("title", metadata.title?.toString().orEmpty())
                put("artist", metadata.artist?.toString().orEmpty())
                put("album", metadata.albumTitle?.toString().orEmpty())
                put("artwork", metadata.artworkUri?.toString().orEmpty())
            })
        }

        val state = JSONObject().apply {
            put("items", items)
            put("index", exoPlayer.currentMediaItemIndex)
            put("position", exoPlayer.currentPosition.coerceAtLeast(0L))
            put("playWhenReady", exoPlayer.playWhenReady)
            put("shuffle", exoPlayer.shuffleModeEnabled)
            put("repeat", exoPlayer.repeatMode)
        }
        preferences.edit().putString(STATE_KEY, state.toString()).apply()
    }

    private fun restorePlayerState(exoPlayer: ExoPlayer) {
        val saved = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
            .getString(STATE_KEY, null) ?: return

        runCatching {
            val state = JSONObject(saved)
            val savedItems = state.getJSONArray("items")
            val items = buildList {
                for (index in 0 until savedItems.length()) {
                    val savedItem = savedItems.getJSONObject(index)
                    val uri = savedItem.optString("uri")
                    if (uri.isBlank()) continue
                    val metadata = MediaMetadata.Builder()
                        .setTitle(savedItem.optString("title"))
                        .setArtist(savedItem.optString("artist"))
                        .setAlbumTitle(savedItem.optString("album"))
                        .apply {
                            savedItem.optString("artwork").takeIf(String::isNotBlank)?.let {
                                setArtworkUri(Uri.parse(it))
                            }
                        }
                        .build()
                    add(
                        MediaItem.Builder()
                            .setMediaId(savedItem.optString("id", uri))
                            .setUri(Uri.parse(uri))
                            .setMediaMetadata(metadata)
                            .build()
                    )
                }
            }
            if (items.isEmpty()) return

            val startIndex = state.optInt("index", 0).coerceIn(items.indices)
            val startPosition = state.optLong("position", 0L).coerceAtLeast(0L)
            exoPlayer.shuffleModeEnabled = state.optBoolean("shuffle", false)
            exoPlayer.repeatMode = state.optInt("repeat", Player.REPEAT_MODE_OFF)
                .coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)
            exoPlayer.setMediaItems(items, startIndex, startPosition)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = state.optBoolean("playWhenReady", false)
        }.onFailure {
            getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                .edit().remove(STATE_KEY).apply()
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "sonora_playback"
        const val STATE_KEY = "player_state"
        const val SAVE_INTERVAL_MS = 5_000L
    }
}
