package org.sonora.android.echo

import android.content.Context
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
import java.util.Base64
import java.util.Locale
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
        val body = candidate.bodyBase64?.let { Base64.getDecoder().decode(it) }
        val method = when (candidate.method) {
            "GET" -> DataSpec.HTTP_METHOD_GET
            "POST" -> DataSpec.HTTP_METHOD_POST
            else -> throw IllegalArgumentException("Unsupported HTTP method")
        }
        require(candidate.kind == EchoSourceKind.PROGRESSIVE || candidate.method == "GET") {
            "HLS and DASH manifests must use GET requests"
        }

        val approvedHosts = candidate.allowedHosts.map { it.lowercase(Locale.ROOT) }.toSet()
        require(Uri.parse(candidate.url).host?.lowercase(Locale.ROOT) in approvedHosts) {
            "Source host is not in the approved host set"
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
                    val requestedUri = dataSpec.uri
                    val requestedHost = requestedUri.host?.lowercase(Locale.ROOT)
                    require(
                        requestedUri.scheme.equals("https", ignoreCase = true) &&
                            requestedHost in approvedHosts &&
                            (requestedUri.port == -1 || requestedUri.port == 443) &&
                            requestedUri.userInfo == null && requestedUri.fragment == null
                    ) {
                        "Stream request destination is not approved; refusing to forward provider headers"
                    }
                    val isRootRequest = requestedUri.toString() == candidate.url
                    val request = dataSpec.buildUpon()
                    if (isRootRequest) {
                        // Provider credentials are attached only to the original stream host.
                        // Approved CDN hosts may serve child segments but never inherit auth.
                        request.setHttpRequestHeaders(headers)
                        request.setHttpMethod(method)
                        if (body != null) request.setHttpBody(body)
                    } else {
                        // Child manifests and segments are GET requests, never replay the root POST body
                        // or the root host's authorization/cookie headers.
                        request.setHttpRequestHeaders(emptyMap())
                            .setHttpMethod(DataSpec.HTTP_METHOD_GET)
                            .setHttpBody(null)
                    }
                    return request.build()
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
