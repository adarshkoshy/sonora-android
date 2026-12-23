package org.sonora.android.echo

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.URI
import java.util.Base64
import java.util.Locale

/**
 * Creates a Media3 source with a dedicated HTTP client for one Echo stream candidate.
 *
 * Redirects are intentionally disabled. Providers that require redirects must first be
 * resolved to an approved final URL by the provider adapter; blindly following redirects
 * could disclose extension-scoped credentials to an unrelated host.
 */
class EchoMediaSourceFactory(
    private val connectTimeoutMs: Int = DEFAULT_TIMEOUT_MS,
    private val readTimeoutMs: Int = DEFAULT_TIMEOUT_MS
) {
    init {
        require(connectTimeoutMs in 1..MAX_TIMEOUT_MS)
        require(readTimeoutMs in 1..MAX_TIMEOUT_MS)
    }

    fun create(candidate: EchoStreamCandidate): MediaSource {
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(connectTimeoutMs.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(readTimeoutMs.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()

        val upstream: DataSource.Factory = OkHttpDataSource.Factory(client)
        val resolved = ResolvingDataSource.Factory(upstream) { original ->
            val uri = URI(original.uri.toString())
            val host = uri.host?.lowercase(Locale.ROOT)
                ?: throw IOException("Stream request has no valid host")
            if (!uri.scheme.equals("https", ignoreCase = true) ||
                host !in candidate.allowedHosts ||
                (uri.port != -1 && uri.port != 443)
            ) {
                throw IOException("Stream request destination is not approved")
            }

            val isRootRequest = original.uri.toString() == candidate.url
            val builder = original.buildUpon()
                .setHttpRequestHeaders(candidate.headers)
            if (isRootRequest) {
                val method = when (candidate.method) {
                    "GET" -> DataSpec.HTTP_METHOD_GET
                    "POST" -> DataSpec.HTTP_METHOD_POST
                    else -> throw IOException("Unsupported Echo playback method")
                }
                builder.setHttpMethod(method)
                candidate.bodyBase64?.let { encoded ->
                    val body = runCatching { Base64.getDecoder().decode(encoded) }
                        .getOrElse { throw IOException("Invalid Echo request body", it) }
                    builder.setHttpBody(body)
                }
            } else {
                // HLS/DASH child manifests and segments are normal GET requests.
                builder.setHttpMethod(DataSpec.HTTP_METHOD_GET)
                builder.setHttpBody(null)
            }
            builder.build()
        }

        val mediaItem = MediaItem.Builder()
            .setMediaId("${candidate.trackStableId}:${candidate.sourceId}")
            .setUri(Uri.parse(candidate.url))
            .apply {
                when (candidate.kind) {
                    EchoSourceKind.HLS -> setMimeType(MimeTypes.APPLICATION_M3U8)
                    EchoSourceKind.DASH -> setMimeType(MimeTypes.APPLICATION_MPD)
                    EchoSourceKind.PROGRESSIVE -> Unit
                }
            }
            .build()

        return when (candidate.kind) {
            EchoSourceKind.HLS -> HlsMediaSource.Factory(resolved).createMediaSource(mediaItem)
            EchoSourceKind.DASH -> DashMediaSource.Factory(resolved).createMediaSource(mediaItem)
            EchoSourceKind.PROGRESSIVE -> ProgressiveMediaSource.Factory(resolved).createMediaSource(mediaItem)
        }
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 15_000
        const val MAX_TIMEOUT_MS = 60_000
    }
}
