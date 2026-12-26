package org.sonora.android

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import org.sonora.android.echo.EchoMedia3SourceFactory
import org.sonora.android.echo.EchoRemoteTrack
import org.sonora.android.echo.EchoStreamCandidate
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import okhttp3.OkHttpClient
import kotlinx.coroutines.*
import kotlinx.coroutines.guava.future
import org.json.JSONArray
import org.json.JSONObject
import org.sonora.android.provider.NavidromeProviderRepository
import org.sonora.android.provider.ProviderPlaybackCommands
import org.sonora.android.provider.ProviderDataSourceFactory

class PlaybackService : MediaSessionService() {
    private val radioSources = RadioSources()
    private val radioScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var radioRevision = 0
    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val sleepTimer = SleepTimer()
    private var echoSourceFactory: EchoMedia3SourceFactory? = null

    private val sleepTimerCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(SessionCommand(SleepTimerCommands.START, Bundle.EMPTY))
                .add(SessionCommand(SleepTimerCommands.CANCEL, Bundle.EMPTY))
                .add(SessionCommand(ProviderPlaybackCommands.PLAY_QUEUE, Bundle.EMPTY))
                .build()
            val available = if (controller.uid == applicationInfo.uid) {
                commands.buildUpon().add(SessionCommand(RADIO_PLAY, Bundle.EMPTY)).build()
            } else commands
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(available)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): com.google.common.util.concurrent.ListenableFuture<SessionResult> {
            return when (customCommand.customAction) {
                RADIO_PLAY -> {
                    if (controller.uid != applicationInfo.uid) {
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
                    }
                    val revision = ++radioRevision
                    radioScope.future {
                        val rows = withContext(Dispatchers.IO) {
                            runCatching { RadioStore(applicationContext).read() }.getOrDefault(emptyList())
                        }
                        val current = session.player.currentMediaItem?.mediaId
                        val refresh = args.getBoolean("refresh")
                        val target = if (refresh) current else "radio:" + args.getString("id")
                        val index = rows.indexOfFirst { it.mediaId == target }
                        val audio = player
                        if (revision != radioRevision || index < 0 || audio == null) {
                            return@future SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)
                        }
                        if (refresh) {
                            val original = audio.currentMediaItem
                            if (original?.localConfiguration?.uri?.toString() == rows[index].address &&
                                original.mediaMetadata.title.toString() == rows[index].name) {
                                // Preserve the live connection while other stations are edited.
                                val oldIndex = audio.currentMediaItemIndex
                                audio.removeMediaItems(oldIndex + 1, audio.mediaItemCount)
                                audio.removeMediaItems(0, oldIndex)
                                if (index > 0) audio.addMediaSources(0, rows.take(index).map(radioSources::source))
                                if (index < rows.lastIndex) audio.addMediaSources(rows.drop(index + 1).map(radioSources::source))
                                return@future SessionResult(SessionResult.RESULT_SUCCESS)
                            }
                        }
                        val resume = !refresh || audio.playWhenReady
                        audio.shuffleModeEnabled = false
                        audio.repeatMode = Player.REPEAT_MODE_OFF
                        audio.setMediaSources(rows.map(radioSources::source), index, C.TIME_UNSET)
                        audio.playWhenReady = resume
                        if (resume) audio.prepare()
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }
                }
                SleepTimerCommands.START -> {
                    val durationMs = args.getLong(SleepTimerCommands.KEY_DURATION_MS, -1L)
                    if (!SleepTimerPolicy.isValid(durationMs)) {
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                    } else {
                        if (player?.mediaItemCount == 0) {
                            Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                        } else {
                            startPersistedSleepTimer(durationMs)
                            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                    }
                }
                ProviderPlaybackCommands.PLAY_QUEUE -> {
                    runCatching {
                        val json = args.getString(ProviderPlaybackCommands.KEY_QUEUE_JSON)
                            ?: error("Provider queue payload is missing")
                        val entries = ProviderPlaybackCommands.decode(json)
                        val startIndex = args.getInt(ProviderPlaybackCommands.KEY_START_INDEX, 0)
                        require(startIndex in entries.indices) { "Invalid provider queue start index" }
                        val items = ProviderPlaybackCommands.mediaItems(entries)
                        val exoPlayer = checkNotNull(player) { "Playback service is not ready" }
                        exoPlayer.setMediaItems(items, startIndex, 0L)
                        exoPlayer.prepare()
                        exoPlayer.play()
                    }.fold(
                        { Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS)) },
                        { Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE)) }
                    )
                }
                SleepTimerCommands.CANCEL -> {
                    cancelSleepTimer(clearPersistedDeadline = true)
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                else -> Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
        }
    }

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
        // The provider API key is carried in a POST body. Disable redirects so a
        // server cannot forward that body to a different host (including 307/308).
        val httpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(java.time.Duration.ofSeconds(15))
            .readTimeout(java.time.Duration.ofSeconds(30))
            .build()
        val httpFactory = OkHttpDataSource.Factory(httpClient)
        val baseDataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val providerDataSourceFactory = ProviderDataSourceFactory(
            this,
            NavidromeProviderRepository(applicationContext),
            baseDataSourceFactory
        )
        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(providerDataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = exoPlayer
        echoSourceFactory = EchoMedia3SourceFactory()

        restorePlayerState(exoPlayer)
        exoPlayer.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (player.playbackState == Player.STATE_IDLE && sleepTimer.isRunning()) {
                    cancelSleepTimer(clearPersistedDeadline = true)
                }
                persistPlayerState(player as ExoPlayer)
            }

            override fun onPlayerError(error: PlaybackException) {
                // Keep the queue recoverable, but don't persist an auto-resume request
                // for a source/decoder failure that would immediately fail again on restart.
                exoPlayer.playWhenReady = false
                persistPlayerState(exoPlayer)
            }
        })

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivity)
            .setCallback(sleepTimerCallback)
            .build()
        restorePersistedSleepTimer()
        handler.postDelayed(savePlaybackState, SAVE_INTERVAL_MS)
    }

    /** Starts a validated Echo stream without persisting transient stream credentials. */
    fun playEchoSource(track: EchoRemoteTrack, candidate: EchoStreamCandidate) {
        val exoPlayer = checkNotNull(player) { "Playback service is not ready" }
        val source = checkNotNull(echoSourceFactory) { "Echo source factory is not ready" }
            .create(track, candidate)
        exoPlayer.setMediaSource(source)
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
        radioScope.cancel()
        sleepTimer.cancel()
        player?.let { exoPlayer ->
            persistPlayerState(exoPlayer)
            exoPlayer.release()
        }
        radioSources.close()
        mediaSession?.release()
        player = null
        mediaSession = null
        super.onDestroy()
    }

    private fun startPersistedSleepTimer(durationMs: Long) {
        val deadline = System.currentTimeMillis() + durationMs
        getSharedPreferences(SLEEP_TIMER_PREFERENCES, MODE_PRIVATE)
            .edit().putLong(SLEEP_TIMER_DEADLINE_KEY, deadline).apply()
        sleepTimer.start(durationMs) {
            clearPersistedSleepTimerDeadline()
            player?.pause()
        }
    }

    private fun restorePersistedSleepTimer() {
        val preferences = getSharedPreferences(SLEEP_TIMER_PREFERENCES, MODE_PRIVATE)
        val deadline = preferences.getLong(SLEEP_TIMER_DEADLINE_KEY, 0L)
        if (deadline <= 0L) return
        val remaining = SleepTimerDeadlinePolicy.remainingMs(
            deadlineEpochMs = deadline,
            nowEpochMs = System.currentTimeMillis()
        )
        if (remaining <= 0L || player?.mediaItemCount == 0) {
            clearPersistedSleepTimerDeadline()
            if (remaining <= 0L) player?.pause()
            return
        }
        sleepTimer.start(remaining) {
            clearPersistedSleepTimerDeadline()
            player?.pause()
        }
    }

    private fun cancelSleepTimer(clearPersistedDeadline: Boolean) {
        sleepTimer.cancel()
        if (clearPersistedDeadline) clearPersistedSleepTimerDeadline()
    }

    private fun clearPersistedSleepTimerDeadline() {
        getSharedPreferences(SLEEP_TIMER_PREFERENCES, MODE_PRIVATE)
            .edit().remove(SLEEP_TIMER_DEADLINE_KEY).apply()
    }

    private fun persistPlayerState(exoPlayer: ExoPlayer) {
        val preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
        if (exoPlayer.mediaItemCount == 0) {
            preferences.edit().remove(STATE_KEY).apply()
            return
        }

        // Echo stream MediaItems contain short-lived, provider-controlled URLs and
        // candidate-scoped credentials. Never write those into the playback snapshot.
        // Navidrome items use credential-free sonora-provider:// opaque identifiers and
        // are intentionally safe to persist.
        val containsTransientRemoteSource = (0 until exoPlayer.mediaItemCount).any { index ->
            val item = exoPlayer.getMediaItemAt(index)
            val scheme = item.localConfiguration?.uri?.scheme?.lowercase()
            item.mediaId.startsWith("echo:") || scheme == "http" || scheme == "https"
        }
        if (containsTransientRemoteSource) {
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
            val restoredItems = buildList {
                for (index in 0 until savedItems.length()) {
                    // A single malformed item should not discard an otherwise usable queue.
                    val restoredItem = runCatching {
                        val savedItem = savedItems.getJSONObject(index)
                        val uri = savedItem.optString("uri")
                        if (uri.isBlank()) return@runCatching null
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
                        index to MediaItem.Builder()
                            .setMediaId(savedItem.optString("id", uri))
                            .setUri(Uri.parse(uri))
                            .setMediaMetadata(metadata)
                            .build()
                    }.getOrNull()
                    if (restoredItem != null) add(restoredItem)
                }
            }
            if (restoredItems.isEmpty()) {
                getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
                    .edit().remove(STATE_KEY).apply()
                return
            }

            // The saved index refers to the original queue. Keep that mapping when
            // malformed/blank entries are filtered so playback resumes on the right item.
            val savedIndex = state.optInt("index", 0)
            val restoredIndices = restoredItems.map { it.first }
            val startIndex = PlaybackQueueRestore.startIndex(
                restoredIndices = restoredIndices,
                savedIndex = savedIndex
            )
            val items = restoredItems.map { it.second }
            val startPosition = PlaybackQueueRestore.startPosition(
                restoredIndices = restoredIndices,
                savedIndex = savedIndex,
                savedPosition = state.optLong("position", 0L)
            )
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
        const val SLEEP_TIMER_PREFERENCES = "sonora_sleep_timer"
        const val SLEEP_TIMER_DEADLINE_KEY = "deadline_epoch_ms"
    }
}
