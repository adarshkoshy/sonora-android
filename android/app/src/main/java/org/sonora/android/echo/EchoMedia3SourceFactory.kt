package org.sonora.android.echo

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import okhttp3.OkHttpClient

/**
 * Creates Media3 sources for validated Echo HTTP candidates.
 *
 * The request metadata is attached to this one source's DataSource instance rather than
 * player-wide defaults, preventing one provider's credentials from leaking into another item.
 */
class EchoMedia3SourceFactory(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000
) {
    init {
        require(connectTimeoutMs in 1..60_000)
        require(readTimeoutMs in 1..60_000)
    }

    fun create(
        track: EchoRemoteTrack,
        candidate: EchoStreamCandidate
    ): MediaSource {
        require(track.stableId == candidate.trackStableId) {
            "Stream candidate does not belong to the selected track"
        }
        require(!candidate.isVideo) { "Video-only Echo sources are not supported" }

        val headers = candidate.headers.toMap()
        val requestPolicy = EchoRequestPolicy(candidate)
        val method = when (candidate.method) {
            "GET" -> DataSpec.HTTP_METHOD_GET
            "POST" -> DataSpec.HTTP_METHOD_POST
            else -> throw IllegalArgumentException("Unsupported HTTP method")
        }
        require(candidate.kind == EchoSourceKind.PROGRESSIVE || candidate.method == "GET") {
            "HLS and DASH manifests must use GET requests"
        }

        // Do not follow redirects: a provider-controlled redirect must not receive the
        // original candidate's authorization headers.
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(java.time.Duration.ofMillis(connectTimeoutMs.toLong()))
            .readTimeout(java.time.Duration.ofMillis(readTimeoutMs.toLong()))
            .callTimeout(java.time.Duration.ofMillis((connectTimeoutMs + readTimeoutMs).toLong()))
            .build()
        val httpFactory = OkHttpDataSource.Factory(client)

        val scopedFactory = ResolvingDataSource.Factory(
            httpFactory,
            object : ResolvingDataSource.Resolver {
                override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                    val overrides = requestPolicy.resolve(dataSpec.uri.toString())
                    return dataSpec.buildUpon()
                        .setHttpRequestHeaders(overrides.headers)
                        .setHttpMethod(
                            when (overrides.method) {
                                "GET" -> DataSpec.HTTP_METHOD_GET
                                "POST" -> DataSpec.HTTP_METHOD_POST
                                else -> throw java.io.IOException("Unsupported Echo request method")
                            }
                        )
                        .setHttpBody(overrides.body)
                        .build()
                }
            }
        )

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

        return DefaultMediaSourceFactory(scopedFactory, DefaultExtractorsFactory()).createMediaSource(item)
    }
}
