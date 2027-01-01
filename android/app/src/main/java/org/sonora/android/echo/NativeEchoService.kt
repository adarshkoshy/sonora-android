package org.sonora.android.echo

import android.content.Context
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.session.*
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import dev.brahmkshatriya.echo.common.clients.*
import dev.brahmkshatriya.echo.common.models.Feed
import dev.brahmkshatriya.echo.common.models.ImageHolder
import dev.brahmkshatriya.echo.common.models.Shelf
import dev.brahmkshatriya.echo.common.models.Streamable
import dev.brahmkshatriya.echo.common.models.Track
import kotlinx.coroutines.*
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.URI
import java.util.UUID

/** Extension objects stay on the service side. Only opaque IDs and display metadata cross Binder. */
internal class EchoCatalog(private val context: Context) {
    private val clients = mutableMapOf<String, ExtensionClient>()
    private val lock = Mutex()
    private val nodes = android.util.LruCache<String, Pair<EchoInstalledPackage, Any>>(3500)

    private fun installedPackages(): List<EchoInstalledPackage> {
        val pinned = EchoPackage.entries.mapNotNull { pkg ->
            pkg.file(context).takeIf { it.isFile }?.let { file ->
                EchoInstalledPackage(pkg.id, pkg.label, pkg.digest, file, 0L, pkg)
            }
        }
        return (pinned + EchoDynamicPackages.installed(context)).distinctBy { it.id }
    }

    private suspend fun client(pkg: EchoInstalledPackage) = lock.withLock {
        val key = "${pkg.id}:${pkg.digest}"
        clients[key] ?: pkg.load(context).also {
            it.onInitialize()
            clients[key] = it
        }
    }

    private fun item(id: String, label: String, track: Track? = null) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder()
            .setTitle(label.take(220))
            .setArtist(track?.subtitleWithOutE?.take(220))
            .setIsBrowsable(track == null)
            .setIsPlayable(track?.isPlayable == Track.Playable.Yes)
            .apply {
                val image = track?.cover as? ImageHolder.NetworkRequestImageHolder
                image?.request?.url?.takeIf { it.startsWith("https://") && it.length <= 1024 }
                    ?.let { setArtworkUri(Uri.parse(it)) }
            }.build())
        .build()

    fun root() = item("root", "Echo extensions")

    suspend fun children(id: String, query: String): List<MediaItem> {
        if (id == "root") return installedPackages()
            .map { item("root/${it.id}", it.label) }
        val pkg = installedPackages().single { it.id == id.split('/')[1] && it.file.isFile }
        val extension = client(pkg)
        val base = "root/${pkg.id}"
        return when (id) {
            base -> {
                // Echo defines selection as an explicit lifecycle callback. Invoke it
                // whenever the user switches back to this provider, not only on first load.
                extension.onExtensionSelected()
                listOfNotNull(
                if (extension is SearchFeedClient) item("$base/search", "Search") else null,
                if (extension is HomeFeedClient) item("$base/home", "Browse") else null,
                if (extension is LibraryFeedClient) item("$base/library", "Library") else null
                )
            }
            "$base/search" -> feed(pkg, (extension as SearchFeedClient).loadSearchFeed(query.take(180)))
            "$base/home" -> feed(pkg, (extension as HomeFeedClient).loadHomeFeed())
            "$base/library" -> feed(pkg, (extension as LibraryFeedClient).loadLibraryFeed())
            else -> {
                val node = checkNotNull(nodes.get(id)).second
                when (node) {
                    is Shelf.Category -> feed(pkg, checkNotNull(node.feed))
                    is Shelf.Lists<*> -> rows(pkg, node.list)
                    is Section -> feed(pkg, node.feed, node.index)
                    is More -> rows(pkg, node.list)
                    else -> error("Unknown extension folder")
                }
            }
        }
    }

    private data class Section(val feed: Feed<Shelf>, val index: Int)
    private data class More(val list: List<*>)

    private fun remember(pkg: EchoInstalledPackage, value: Any, title: String): MediaItem {
        val id = "root/${pkg.id}/${UUID.randomUUID()}"
        nodes.put(id, pkg to value)
        return item(id, title, value as? Track)
    }

    private suspend fun feed(pkg: EchoInstalledPackage, feed: Feed<Shelf>, index: Int? = null): List<MediaItem> {
        if (index == null && feed.tabs.isNotEmpty()) return feed.tabs.mapIndexed { i, tab ->
            remember(pkg, Section(feed, i), tab.title)
        }
        val page = feed.getPagedData(index?.let { feed.tabs[it] }).pagedData.loadPage(null)
        return rows(pkg, page.data)
    }

    private fun rows(pkg: EchoInstalledPackage, values: List<*>): List<MediaItem> = buildList {
        values.take(80).forEach { value ->
            when (val entry = if (value is Shelf.Item) value.media else value) {
                is Track -> add(remember(pkg, entry, entry.title))
                is Shelf.Category -> if (entry.feed != null) add(remember(pkg, entry, entry.title))
                is Shelf.Lists<*> -> add(remember(pkg, entry, entry.title))
            }
        }
        if (values.size > 80) add(remember(pkg, More(values.subList(80, values.size)), "More"))
    }

    suspend fun resolve(id: String): MediaSource {
        val (pkg, entry) = checkNotNull(nodes.get(id))
        val extension = client(pkg) as TrackClient
        val track = extension.loadTrack(entry as Track, false)
        val remote = EchoRemoteTrack(pkg.id, id, track.title, listOf(track.subtitleWithOutE.orEmpty()),
            null, null, item(id, track.title, track).mediaMetadata.artworkUri?.toString())
        for (server in track.servers.sortedByDescending { it.quality }) {
            // The OPML catalog still advertises its resolver as HTTP. The same endpoint
            // supports TLS. Keep cleartext disabled for both the resolver and the actual stream.
            val resolver = if (pkg.pinned == EchoPackage.TUNE && server.id.startsWith("http://opml.radiotime.com/")) {
                server.copy(id = "https://" + server.id.removePrefix("http://"))
            } else server
            val media = extension.loadStreamableMedia(resolver, false) as? Streamable.Media.Server ?: continue
            if (media.merged && media.sources.size > 1) continue
            for (source in media.sources.filterIsInstance<Streamable.Source.Http>()) {
                if (source.isVideo || source.decryption != null) continue
                val req = source.request
                val host = runCatching { URI(req.url).host }.getOrNull() ?: continue
                val kind = when (source.type) {
                    Streamable.SourceType.HLS -> EchoSourceKind.HLS
                    Streamable.SourceType.DASH -> EchoSourceKind.DASH
                    else -> EchoSourceKind.PROGRESSIVE
                }
                val http = EchoHttpSource(EchoHttpRequest(req.url, req.headers, req.method.name, req.bodyBase64),
                    kind, source.quality, source.title, source.isLive)
                val candidate = runCatching { EchoStreamMapper(setOf(host)).map(remote, id, http) }
                    .getOrNull() ?: continue
                return EchoMedia3SourceFactory().create(remote, candidate)
            }
        }
        error("No compatible HTTPS audio source")
    }
}

class NativeEchoService : MediaLibraryService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val catalog by lazy { EchoCatalog(this) }
    private lateinit var session: MediaLibrarySession

    override fun onCreate() {
        super.onCreate()
        val fallback = DefaultMediaSourceFactory(this)
        val factory = object : MediaSource.Factory by fallback {
            override fun createMediaSource(mediaItem: MediaItem): MediaSource =
                checkNotNull(mediaItem.localConfiguration?.tag as? MediaSource)
        }
        val player = ExoPlayer.Builder(this).setMediaSourceFactory(factory)
            .setAudioAttributes(AudioAttributes.DEFAULT, true).setHandleAudioBecomingNoisy(true).build()
        session = MediaLibrarySession.Builder(this, player, Callback()).setId("sonora-echo").build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    private inner class Callback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?
        ) = scope.future { LibraryResult.ofItem(catalog.root(), null) }

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: LibraryParams?
        ) = scope.future {
            val query = params?.extras?.getString("search_query").orEmpty()
            val results = withTimeout(18_000) { catalog.children(parentId, query) }
            LibraryResult.ofItemList(results, null)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long
        ) = scope.future {
            // Radio providers return live stations. Resolve only the requested station.
            val item = mediaItems[startIndex.coerceAtLeast(0)]
            val source = try {
                withTimeout(18_000) { catalog.resolve(item.mediaId) }
            } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                withContext(Dispatchers.Main) {
                    mediaSession.sendError(controller, SessionError(SessionError.ERROR_IO, "Station unavailable"))
                }
                return@future MediaSession.MediaItemsWithStartPosition(emptyList(), C.INDEX_UNSET, C.TIME_UNSET)
            }
            val local = source.mediaItem.buildUpon().setTag(source).build()
            MediaSession.MediaItemsWithStartPosition(listOf(local), 0, C.TIME_UNSET)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        session.player.release()
        session.release()
        super.onDestroy()
    }
}
