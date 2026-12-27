package org.sonora.android

import android.net.Uri
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.prepareGet
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A separate, credential-free network stack for user-entered station URLs only. */
internal class RadioSources {
    private val plain = lazy {
        HttpClient(CIO) {
            expectSuccess = true
            engine {
                requestTimeout = 0
                endpoint.connectTimeout = 10_000
                endpoint.socketTimeout = 25_000
            }
        }
    }

    private val tls = OkHttpDataSource.Factory(OkHttpClient.Builder()
        .followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()).setUserAgent("Sonora Radio")

    private val factory = DefaultMediaSourceFactory(
        DataSource.Factory { StationDataSource(tls) { plain.value } }, DefaultExtractorsFactory()
    )

    fun source(station: RadioStation) = factory.createMediaSource(station.mediaItem())
    fun close() { if (plain.isInitialized()) plain.value.close() }
}

// Resolve short station listings on Media3's loader thread. HLS manifests go to Media3 intact.
private class StationDataSource(
    private val tls: DataSource.Factory,
    private val plain: () -> HttpClient
) : BaseDataSource(true) {
    private var upstream: DataSource? = null
    private var channel: ByteReadChannel? = null
    private var address: Uri? = null
    private var started = false

    override fun getUri(): Uri? = upstream?.uri ?: address
    override fun getResponseHeaders() = upstream?.responseHeaders ?: emptyMap()

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        var url = dataSpec.uri.toString()
        try {
            repeat(4) {
                val target = url.toHttpUrlOrNull() ?: throw IOException("Invalid station URL")
                if (target.username.isNotEmpty() || target.password.isNotEmpty()) throw IOException("Unexpected credentials")
                address = Uri.parse(url)
                val length = if (target.isHttps) {
                    val source = tls.createDataSource()
                    upstream = source
                    source.open(dataSpec.withUri(address!!))
                } else {
                    // Keep cleartext limited to explicitly added HTTP stations. No app-wide opt-in.
                    if (dataSpec.uri.scheme != "http") throw IOException("Insecure stream redirect")
                    channel = runBlocking { plain().prepareGet(url).body<ByteReadChannel>() }
                    -1L
                }
                val suffix = target.encodedPath.substringAfterLast('.').lowercase()
                val type = responseHeaders.entries.firstOrNull { it.key.equals("Content-Type", true) }
                    ?.value?.firstOrNull()?.substringBefore(';')?.lowercase()
                val listing = suffix in setOf("pls", "m3u") ||
                    (suffix != "m3u8" && type in setOf("audio/x-scpls", "audio/x-mpegurl"))
                if (!listing) {
                    transferStarted(dataSpec)
                    started = true
                    return length
                }
                val bytes = ByteArray(65537)
                var size = 0
                while (size < bytes.size) {
                    val count = readStream(bytes, size, bytes.size - size)
                    if (count < 0) break
                    size += count
                }
                closeStream()
                if (size == bytes.size) throw IOException("Station playlist too large")
                val next = stationAddress(bytes.decodeToString(0, size)) ?: throw IOException("Empty station playlist")
                url = target.resolve(next)?.toString() ?: throw IOException("Invalid station playlist")
            }
            throw IOException("Too many station playlists")
        } catch (error: Exception) {
            closeStream()
            throw IOException("Unable to open station", error)
        }
    }

    private fun readStream(buffer: ByteArray, offset: Int, length: Int): Int =
        upstream?.read(buffer, offset, length) ?: runBlocking {
            channel?.readAvailable(buffer, offset, length) ?: -1
        }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        try {
            return readStream(buffer, offset, length).also { if (it > 0) bytesTransferred(it) }
        } catch (e: Exception) {
            throw IOException("Radio connection interrupted", e)
        }
    }

    private fun closeStream() {
        channel?.cancel()
        channel = null
        upstream?.close()
        upstream = null
    }

    override fun close() {
        closeStream()
        address = null
        if (started) {
            started = false
            transferEnded()
        }
    }
}

internal fun stationAddress(listing: String): String? {
    val lines = listing.removePrefix("\uFEFF").lineSequence().map { it.trim() }
        .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith(";") }.toList()
    val pls = lines.firstOrNull()?.equals("[playlist]", true) == true
    return if (pls) lines.firstOrNull { it.matches(Regex("(?i)file[0-9]+\\s*=.+")) }
        ?.substringAfter('=')?.trim() else lines.firstOrNull()
}
