package org.sonora.android

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.resumeWithException

internal data class EchoFolder(val id: String, val title: String, val query: String = "") {
    val search get() = id.startsWith("root/") && id.count { it == '/' } == 2 && id.endsWith("/search")
}

internal data class EchoState(
    val path: List<EchoFolder> = emptyList(),
    val items: List<MediaItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val nowPlaying: AudioTrack? = null,
    val host: String? = null
)

// Echo keeps its extensions, credentials, stream headers and decoder inside its own service.
internal class EchoBrowserModel(
    private val app: Application,
    private val tokenFor: (ComponentName) -> SessionToken
) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, { SessionToken(app, it) })

    private val mutable = MutableStateFlow(EchoState())
    val state = mutable.asStateFlow()
    var browser: MediaBrowser? = null
        private set
    private var request: Job? = null
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player !== browser || state.value.nowPlaying == null) return
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                events.contains(Player.EVENT_MEDIA_METADATA_CHANGED)) {
                mutable.value = state.value.copy(nowPlaying = player.currentMediaItem?.asTrack())
            }
        }
    }

    private fun MediaItem.asTrack() = AudioTrack(
        Long.MIN_VALUE + mediaId.hashCode().toLong().and(0xffffffffL),
        mediaMetadata.title?.toString() ?: "Echo",
        mediaMetadata.artist?.toString().orEmpty(),
        mediaMetadata.albumTitle?.toString().orEmpty(),
        Uri.EMPTY, mediaMetadata.artworkUri?.takeIf { it.scheme == "https" }, 0L
    )

    private suspend fun <T> ListenableFuture<T>.result(): T = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel(false) }
        addListener({
            if (cont.isActive) {
                try {
                    cont.resumeWith(Result.success(get()))
                } catch (e: Exception) {
                    cont.resumeWithException(e)
                }
            }
        }, app.mainExecutor)
    }

    private suspend fun connect(): MediaBrowser {
        browser?.takeIf { it.isConnected }?.let { return it }
        val base = "dev.brahmkshatriya.echo"
        for (pkg in listOf(base, "$base.nightly")) {
            val component = ComponentName(pkg, "$base.playback.PlayerService")
            try {
                val client = MediaBrowser.Builder(app, tokenFor(component))
                    .setListener(object : MediaBrowser.Listener {
                        override fun onDisconnected(controller: MediaController) {
                            if (browser !== controller) return
                            request?.cancel()
                            browser = null
                            mutable.value = EchoState(error = "Echo disconnected. Open Echo and reconnect.")
                        }
                    }).buildAsync().result()
                browser = client
                client.addListener(listener)
                mutable.value = state.value.copy(host = pkg)
                return client
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Stable and Nightly have different package names.
            }
        }
        error("Echo unavailable")
    }

    fun browse(path: List<EchoFolder> = state.value.path) {
        request?.cancel()
        mutable.value = state.value.copy(loading = true, path = path, error = null, items = emptyList())
        request = viewModelScope.launch {
            try {
                withTimeout(20_000) {
                    val client = connect()
                    val folder = path.lastOrNull() ?: EchoFolder(
                        checkNotNull(client.getLibraryRoot(null).result().value).mediaId, "Echo extensions"
                    )
                    val current = path.ifEmpty { listOf(folder) }
                    val items = if (folder.search && folder.query.isBlank()) emptyList() else {
                        val params = LibraryParams.Builder().setExtras(Bundle().apply {
                            putString("search_query", folder.query)
                        }).build()
                        checkNotNull(client.getChildren(folder.id, 0, 100, params).result().value).toList()
                    }
                    mutable.value = state.value.copy(path = current, items = items, loading = false)
                }
            } catch (_: TimeoutCancellationException) {
                mutable.value = state.value.copy(loading = false, error = "Echo took too long to respond.")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutable.value = state.value.copy(loading = false, error = if (browser == null)
                    "Install Echo or Echo Nightly and enable music extensions in Echo, then reconnect."
                else "Couldn’t load this section. Check the extension in Echo.")
            }
        }
    }

    fun play(item: MediaItem, local: MediaController?) {
        val client = browser ?: return
        if (!client.isConnected || !client.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) ||
            !client.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)) {
            mutable.value = state.value.copy(error = "This Echo session does not allow playback.")
            return
        }
        val queue = state.value.items.filter { it.mediaMetadata.isPlayable == true }
        val index = queue.indexOf(item)
        if (index < 0) return
        local?.pause()
        mutable.value = state.value.copy(nowPlaying = item.asTrack(), error = null)
        client.setMediaItems(queue, index, 0)
        client.prepare()
        client.play()
    }

    fun returnToLocal() {
        if (state.value.nowPlaying != null) browser?.pause()
        mutable.value = state.value.copy(nowPlaying = null)
    }

    override fun onCleared() {
        request?.cancel()
        browser?.release()
        browser = null
    }
}
