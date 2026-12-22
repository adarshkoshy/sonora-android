package org.sonora.android.echo

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ForwardingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import java.util.Base64

/**
 * Creates Media3 sources for validated Echo HTTP candidates.
 *
 * The request metadata is attached to this one source's DataSource instance rather than
 * player-wide defaults, preventing one provider's credentials from leaking into another item.
 */
class EchoMedia3SourceFactory(
    context: Context,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000
) {
    private val appContext = context.applicationContext

    fun create(
        track: EchoRemoteTrack,
        candidate: EchoStreamCandidate
    ): MediaSource {
        require(track.stableId == candidate.trackStableId) {
            "Stream candidate does not belong to the selected track"
        }
        require(!candidate.isVideo) { "Video-only Echo sources are not supported" }

        val headers = candidate.headers.toMap()
        val body = candidate.bodyBase64?.let { Base64.getDecoder().decode(it) }
        val method = when (candidate.method) {
            "GET" -> DataSpec.HTTP_METHOD_GET
            "HEAD" -> DataSpec.HTTP_METHOD_HEAD
            "POST" -> DataSpec.HTTP_METHOD_POST
            else -> throw IllegalArgumentException("Unsupported HTTP method")
        }
        require(candidate.kind == EchoSourceKind.PROGRESSIVE || candidate.method == "GET") {
            "HLS and DASH manifests must use GET requests"
        }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(connectTimeoutMs)
            .setReadTimeoutMs(readTimeoutMs)
            .setAllowCrossProtocolRedirects(false)

        val scopedFactory = DataSource.Factory {
            val upstream = httpFactory.createDataSource()
            object : ForwardingDataSource(upstream) {
                override fun open(dataSpec: DataSpec): Long {
                    val request = dataSpec.buildUpon()
                        .setHttpMethod(method)
                        .setHttpRequestHeaders(headers)
                    if (body != null) request.setHttpBody(body)
                    return super.open(request.build())
                }
            }
        }

        val mimeType = when (candidate.kind) {
            EchoSourceKind.PROGRESSIVE -> null
            EchoSourceKind.HLS -> MimeTypes.APPLICATION_M3U8
            EchoSourceKind.DASH -> MimeTypes.APPLICATION_MPD
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artists.joinToString(", "))
            .setAlbumTitle(track.album)
            .apply {
                track.artworkUrl?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()
        val item = MediaItem.Builder()
            .setMediaId(track.stableId)
            .setUri(Uri.parse(candidate.url))
            .setMediaMetadata(metadata)
            .apply { mimeType?.let(::setMimeType) }
            .build()

        return DefaultMediaSourceFactory(appContext, scopedFactory).createMediaSource(item)
    }
}
