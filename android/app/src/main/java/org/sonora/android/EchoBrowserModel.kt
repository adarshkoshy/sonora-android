package org.sonora.android

import android.app.Application
import org.sonora.android.echo.EchoPackage
import org.sonora.android.echo.EchoDynamicPackages
import org.sonora.android.echo.NativeEchoService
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
    val installing: Boolean = false,
    val installedExtensions: List<androidx.media3.common.MediaItem> = emptyList()
)

// Sonora owns the native extension session. No other Android application is required.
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
        mediaMetadata.artist?.toString().orEmpty().ifBlank { "Echo radio" },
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
        val component = ComponentName(app, NativeEchoService::class.java)
        val client = MediaBrowser.Builder(app, tokenFor(component))
            .setListener(object : MediaBrowser.Listener {
                override fun onError(controller: MediaController, sessionError: androidx.media3.session.SessionError) {
                    if (browser === controller) {
                        mutable.value = state.value.copy(nowPlaying = null,
                            error = "No compatible stream. Choose a station with an available HTTPS source.")
                    }
                }

                override fun onDisconnected(controller: MediaController) {
                    if (browser !== controller) return
                    request?.cancel()
                    browser = null
                    mutable.value = EchoState(error = "The extension service stopped. Tap retry to restart it.")
                }
            }).buildAsync().result()
        browser = client
        client.addListener(listener)
        return client
    }

    fun install(pkg: EchoPackage? = null, uri: Uri? = null) {
        if (state.value.installing) return
        mutable.value = state.value.copy(installing = true, error = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (pkg != null) pkg.download(app)
                    else checkNotNull(app.contentResolver.openInputStream(checkNotNull(uri))).use {
                        EchoPackage.install(app, it)
                    }
                }
                mutable.value = state.value.copy(installing = false)
                browse(emptyList())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutable.value = state.value.copy(installing = false, error = if (uri != null)
                    "Unrecognized file. Choose a listed .eapk version with its original checksum."
                else "Download failed. Check your connection or import the listed release from a file.")
            }
        }
    }

    fun installRelease(asset: EchoReleaseAsset, expectedId: String, label: String, releaseEndpoint: String) {
        if (state.value.installing) return
        mutable.value = state.value.copy(installing = true, error = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    EchoDynamicPackages.installFromRelease(app, asset, expectedId, label, releaseEndpoint)
                }
                mutable.value = state.value.copy(installing = false)
                browse(emptyList())
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                mutable.value = state.value.copy(
                    installing = false,
                    error = error.message ?: "Echo extension could not be verified or installed.",
                )
            }
        }
    }

    fun remove(pkg: EchoPackage) {
        if (state.value.nowPlaying != null) {
            returnToLocal()
            browser?.clearMediaItems()
        }
        if (pkg.file(app).delete()) browse(emptyList())
        else mutable.value = state.value.copy(error = "Could not remove the extension.")
    }

    fun selectExtension(id: String, title: String) {
        val root = state.value.path.firstOrNull() ?: EchoFolder("root", "Echo extensions")
        browse(listOf(root, EchoFolder("root/$id", title)))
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
                    mutable.value = state.value.copy(
                        path = current,
                        items = items,
                        installedExtensions = if (folder.id == "root") items else state.value.installedExtensions,
                        loading = false
                    )
                }
            } catch (_: TimeoutCancellationException) {
                mutable.value = state.value.copy(loading = false, error = "Echo took too long to respond.")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutable.value = state.value.copy(loading = false, error = if (browser == null)
                    "Could not start Sonora's extension service."
                else "Couldn’t load this section. Check your connection or refresh the extension.")
            }
        }
    }

    fun search(query: String) {
        val normalized = query.trim().take(180)
        if (normalized.isBlank()) {
            browse(state.value.path)
            return
        }
        val currentPath = state.value.path
        val root = currentPath.firstOrNull() ?: EchoFolder("root", "Echo extensions")
        val extension = currentPath.getOrNull(1)
        if (extension == null || extension.id == "root") {
            mutable.value = state.value.copy(
                loading = false,
                error = "Select an Echo music extension before searching online."
            )
            return
        }
        val searchFolder = EchoFolder("${extension.id}/search", "Search", normalized)
        browse(listOf(root, extension, searchFolder))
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
        client.stop()
        client.clearMediaItems()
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
