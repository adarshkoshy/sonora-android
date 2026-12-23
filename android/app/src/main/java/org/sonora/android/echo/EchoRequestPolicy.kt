package org.sonora.android.echo

import java.net.URI
import java.util.Base64
import java.util.Locale

data class EchoResolvedRequest(val method: String, val headers: Map<String, String>, val body: ByteArray?)

/** Request policy keeps provider credentials on the original stream host only. */
class EchoRequestPolicy(private val candidate: EchoStreamCandidate) {
    private val approvedHosts = candidate.allowedHosts.map { it.lowercase(Locale.ROOT) }.toSet()
    private val rootUri = URI(candidate.url)
    private val rootHost = rootUri.host?.lowercase(Locale.ROOT)
        ?: throw IllegalArgumentException("Root stream URL has no host")
    private val rootBody = candidate.bodyBase64?.let {
        runCatching { Base64.getDecoder().decode(it) }
            .getOrElse { error -> throw IllegalArgumentException("Invalid Echo request body", error) }
    }

    init {
        require(approvedHosts.isNotEmpty()) { "At least one approved stream host is required" }
        require(rootUri.scheme.equals("https", true)) { "Only HTTPS stream URLs are allowed" }
        require(rootHost in approvedHosts) { "Root stream host is not approved" }
        require(rootUri.port == -1 || rootUri.port == 443) { "Only the default HTTPS port is allowed" }
        require(rootUri.userInfo == null && rootUri.fragment == null) { "Unsafe root stream URL" }
        require(candidate.method in setOf("GET", "POST")) { "Unsupported Echo request method" }
        require(candidate.bodyBase64 == null || candidate.method == "POST") { "Request body requires POST" }
    }

    fun resolve(requestUrl: String): EchoResolvedRequest {
        val uri = URI(requestUrl)
        val host = uri.host?.lowercase(Locale.ROOT)
            ?: throw IllegalArgumentException("Stream request has no valid host")
        require(uri.scheme.equals("https", true)) { "Only HTTPS stream requests are allowed" }
        require(host in approvedHosts) { "Stream request host is not approved" }
        require(uri.port == -1 || uri.port == 443) { "Only the default HTTPS port is allowed" }
        require(uri.userInfo == null && uri.fragment == null) { "Unsafe stream request URL" }

        val isRoot = uri.toASCIIString() == rootUri.toASCIIString()
        val requestHeaders = if (host == rootHost) candidate.headers.toMap() else emptyMap()
        return EchoResolvedRequest(
            method = if (isRoot) candidate.method else "GET",
            headers = requestHeaders,
            body = if (isRoot) rootBody?.copyOf() else null
        )
    }
}
