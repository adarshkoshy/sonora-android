package org.sonora.android.echo

import java.net.URI
import java.util.Base64
import java.util.Locale

/**
 * Validates and maps an Echo HTTP source into Sonora's provider-neutral playback model.
 *
 * Host matching is exact by design. Redirect destinations must be checked by the eventual
 * Media3 DataSource layer as well; this mapper alone cannot enforce redirect policy.
 */
class EchoStreamMapper(
    private val allowedHosts: Set<String>,
    private val maxHeaders: Int = 64,
    private val maxBodyBytes: Int = 64 * 1024
) {
    private val normalizedHosts = allowedHosts.map { it.lowercase(Locale.ROOT) }.toSet()

    fun map(
        track: EchoRemoteTrack,
        sourceId: String,
        source: EchoHttpSource
    ): EchoStreamCandidate {
        require(track.providerId.isNotBlank()) { "Provider ID is required" }
        require(track.trackId.isNotBlank()) { "Track ID is required" }
        require(sourceId.isNotBlank()) { "Source ID is required" }

        val uri = URI(source.request.url)
        require(uri.scheme.equals("https", ignoreCase = true)) { "Only HTTPS stream URLs are allowed" }
        require(uri.userInfo == null) { "User information in stream URLs is not allowed" }
        require(uri.fragment == null) { "URL fragments are not allowed" }
        val host = uri.host?.lowercase(Locale.ROOT)
            ?: throw IllegalArgumentException("A valid stream host is required")
        require(host in normalizedHosts) { "Stream host is not approved" }
        require(uri.port == -1 || uri.port == 443) { "Only the default HTTPS port is allowed" }

        val method = source.request.method.uppercase(Locale.ROOT)
        require(method in ALLOWED_METHODS) { "HTTP method is not supported for playback" }

        val headers = validateHeaders(source.request.headers)
        val body = source.request.bodyBase64
        if (body != null) {
            require(method == "POST") { "A request body is only supported for POST" }
            val decoded = runCatching { Base64.getDecoder().decode(body) }
                .getOrElse { throw IllegalArgumentException("Request body is not valid Base64") }
            require(decoded.size <= maxBodyBytes) { "Request body exceeds the playback limit" }
        }

        return EchoStreamCandidate(
            trackStableId = track.stableId,
            sourceId = sourceId,
            url = uri.toASCIIString(),
            headers = headers,
            allowedHosts = normalizedHosts,
            method = method,
            bodyBase64 = body,
            kind = source.kind,
            quality = source.quality,
            title = source.title,
            isLive = source.isLive,
            isVideo = source.isVideo
        )
    }

    private fun validateHeaders(input: Map<String, String>): Map<String, String> {
        require(input.size <= maxHeaders) { "Too many request headers" }
        val result = linkedMapOf<String, String>()
        input.forEach { (name, value) ->
            require(HEADER_NAME.matches(name)) { "Invalid HTTP header name" }
            require(name.lowercase(Locale.ROOT) !in FORBIDDEN_HEADERS) {
                "Connection-managed HTTP header is not allowed"
            }
            require(value.length <= MAX_HEADER_VALUE_LENGTH) { "HTTP header value is too long" }
            require(value.none { it == '\r' || it == '\n' || (it.code < 0x20 && it != '\t') || it.code == 0x7f }) {
                "HTTP header value contains control characters"
            }
            result[name] = value
        }
        return result.toMap()
    }

    private companion object {
        val ALLOWED_METHODS = setOf("GET", "POST")
        val HEADER_NAME = Regex("^[A-Za-z0-9!#$%&*+.^_|~-]+$")
        val FORBIDDEN_HEADERS = setOf(
            "host", "content-length", "transfer-encoding", "connection",
            "proxy-authorization", "proxy-authenticate", "te", "trailer", "upgrade"
        )
        const val MAX_HEADER_VALUE_LENGTH = 8 * 1024
    }
}
