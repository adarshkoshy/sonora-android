package org.sonora.android.provider

import android.net.Uri
import java.net.URLEncoder

/**
 * Resolves a credential-free queue URI into an ephemeral authenticated POST request.
 * The returned body must only be held by the active DataSource and never persisted/logged.
 */
data class ProviderStreamRequest(
    val uri: Uri,
    val body: ByteArray
)

object ProviderStreamRequestFactory {
    const val URI_SCHEME = "sonora-provider"

    fun opaqueUri(accountId: String, songId: String): Uri {
        require(accountId.isNotBlank() && songId.isNotBlank())
        return Uri.Builder()
            .scheme(URI_SCHEME)
            .appendPath(accountId)
            .appendPath(songId)
            .build()
    }

    fun create(
        opaqueUri: Uri,
        baseUrl: String,
        apiKey: String,
        clientName: String = "Sonora"
    ): ProviderStreamRequest? {
        if (opaqueUri.scheme != URI_SCHEME || opaqueUri.authority != null ||
            opaqueUri.query != null || opaqueUri.fragment != null) return null
        val segments = opaqueUri.pathSegments
        if (segments.size != 2 || segments.any(String::isBlank)) return null
        if (apiKey.isBlank()) return null
        val normalizedBase = normalizeNavidromeBaseUrl(baseUrl) ?: return null
        val endpoint = Uri.parse("$normalizedBase/rest/stream")
        // Navidrome uses "format=raw" to request original bytes without transcoding.
        // "f" controls the Subsonic response format (XML/JSON), not audio format.
        val fields = linkedMapOf(
            "id" to segments[1],
            "apiKey" to apiKey,
            "v" to "1.16.1",
            "c" to clientName,
            "format" to "raw"
        )
        val body = fields.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }.toByteArray(Charsets.UTF_8)
        return ProviderStreamRequest(endpoint, body)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
}
