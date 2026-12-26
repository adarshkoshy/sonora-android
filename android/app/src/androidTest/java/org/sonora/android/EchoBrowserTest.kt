package org.sonora.android

import android.app.Application
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.Futures
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

/** A local Android Auto library with the folder IDs and search extras used by legacy Echo. */
class EchoBrowserTest {
    private class Host(context: Context) : MediaLibraryService() {
        init { attachBaseContext(context) }
        override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = null
    }

    private fun item(id: String, playable: Boolean = false) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(id)
            .setIsBrowsable(!playable).setIsPlayable(playable).build())
        .build()

    @Test
    fun browsesSearchesAndRoutesAQueueToTheHost() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        withContext(Dispatchers.Main) {
            val player = ExoPlayer.Builder(app).build()
            val callback = object : MediaLibrarySession.Callback {
                // Like Echo, resolve the opaque auto/ IDs inside the service. Controllers
                // receive metadata and never need a stream URI or request credentials.
                override fun onAddMediaItems(
                    mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>
                ) = Futures.immediateFuture(mediaItems.map { item ->
                    require(item.mediaId.startsWith("auto/"))
                    val header = java.nio.ByteBuffer.allocate(44 + 32000)
                        .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    header.put("RIFF".toByteArray()).putInt(32036).put("WAVEfmt ".toByteArray())
                        .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
                        .putShort(2).putShort(16).put("data".toByteArray()).putInt(32000)
                    val silence = android.util.Base64.encodeToString(header.array(), android.util.Base64.NO_WRAP)
                    item.buildUpon().setUri("data:audio/wav;base64,$silence").build()
                }.toMutableList())

                override fun onGetLibraryRoot(
                    session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?
                ) = Futures.immediateFuture(LibraryResult.ofItem(item("root"), null))

                override fun onGetChildren(
                    session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
                    page: Int, pageSize: Int, params: LibraryParams?
                ) = Futures.immediateFuture(LibraryResult.ofItemList(when (parentId) {
                    "root" -> listOf(item("root/local"))
                    "root/local" -> listOf(item("root/local/search"))
                    "root/local/search" -> if (params?.extras?.getString("search_query") == "fixture")
                        listOf(item("auto/one", true), item("auto/two", true)) else emptyList()
                    else -> emptyList()
                }, null))
            }
            val session = MediaLibrarySession.Builder(Host(app), player, callback).build()
            val model = EchoBrowserModel(app) { session.token }
            try {
                suspend fun open(path: List<EchoFolder>): EchoState {
                    model.browse(path)
                    return withTimeout(5000) { model.state.first { !it.loading } }
                        .also { assertNull(it.error) }
                }
                val root = open(emptyList())
                val provider = open(root.path + EchoFolder(root.items.single().mediaId, "Local"))
                val search = EchoFolder(provider.items.single().mediaId, "Search")
                assertTrue(open(provider.path + search).items.isEmpty())
                val results = open(provider.path + search.copy(query = "fixture"))
                model.play(results.items.last(), null)
                withTimeout(5000) { while (player.mediaItemCount != 2 || !player.isPlaying) delay(10) }
                assertEquals("auto/two", player.currentMediaItem?.mediaId)
                model.returnToLocal()
                assertNull(model.state.value.nowPlaying)
            } finally {
                model.browser?.release()
                session.release()
                player.release()
            }
        }
    }
}
