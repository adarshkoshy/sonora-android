package org.sonora.android

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/**
 * A release candidate is only a preview until the separate Echo package verifier
 * checks the downloaded bytes and package structure. This resolver never installs.
 */
internal data class EchoReleaseAsset(
    val tag: String,
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String
) {
    val isDigestPinned: Boolean get() = sha256.matches(Regex("[0-9a-f]{64}"))
}

internal fun isSupportedEchoReleaseEndpoint(value: String): Boolean {
    // Reject query/fragment text before URL normalization; the endpoint is a fixed public API route.
    if ('?' in value || '#' in value) return false
    val url = value.toHttpUrlOrNull() ?: return false
    return url.isHttps && url.host == "api.github.com" &&
        url.username.isEmpty() && url.password.isEmpty() && url.port == 443 &&
        url.encodedQuery == null && url.encodedFragment == null &&
        url.encodedPath.matches(Regex("/repos/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+/releases/latest"))
}

/** Re-checks that a previously resolved asset still belongs to the selected repository and tag. */
internal fun isEchoReleaseAssetBoundToEndpoint(
    asset: EchoReleaseAsset,
    releaseEndpoint: String,
): Boolean {
    if (!asset.isDigestPinned || !isSupportedEchoReleaseEndpoint(releaseEndpoint)) return false
    val endpoint = releaseEndpoint.toHttpUrlOrNull() ?: return false
    val owner = endpoint.pathSegments.getOrNull(1) ?: return false
    val repository = endpoint.pathSegments.getOrNull(2) ?: return false
    val url = asset.downloadUrl.toHttpUrlOrNull() ?: return false
    val expectedSegments = listOf(owner, repository, "releases", "download", asset.tag, asset.name)
    return url.isHttps && url.host == "github.com" &&
        url.username.isEmpty() && url.password.isEmpty() && url.port == 443 &&
        url.query == null && url.fragment == null &&
        url.pathSegments == expectedSegments
}

/**
 * Parses GitHub's latest-release response. Only bounded, HTTPS GitHub release
 * assets with an explicit SHA-256 digest are returned. Source archives and
 * checksum-less binaries remain unavailable for installation.
 */
internal fun parseEchoReleaseAssets(json: String, releaseEndpoint: String): List<EchoReleaseAsset> {
    if (!isSupportedEchoReleaseEndpoint(releaseEndpoint)) return emptyList()
    val endpoint = releaseEndpoint.toHttpUrlOrNull() ?: return emptyList()
    val expectedOwner = endpoint.pathSegments.getOrNull(1) ?: return emptyList()
    val expectedRepo = endpoint.pathSegments.getOrNull(2) ?: return emptyList()
    val release = JSONObject(json)
    val tag = release.optString("tag_name").trim()
    if (tag.isBlank()) return emptyList()
    val assets = release.optJSONArray("assets") ?: return emptyList()
    return (0 until assets.length()).mapNotNull { index ->
        val asset = assets.optJSONObject(index) ?: return@mapNotNull null
        val name = asset.optString("name").trim()
        if (name.isBlank() || name.contains('/') || name.contains('\\') ||
            (!name.endsWith(".eapk", true) && !name.endsWith(".apk", true))) return@mapNotNull null
        val url = asset.optString("browser_download_url").toHttpUrlOrNull()
            ?.takeIf {
                val segments = it.pathSegments
                it.isHttps && it.host == "github.com" &&
                    it.username.isEmpty() && it.password.isEmpty() && it.port == 443 &&
                    it.encodedQuery == null && it.encodedFragment == null &&
                    segments.size == 6 && segments[0] == expectedOwner && segments[1] == expectedRepo &&
                    segments[2] == "releases" && segments[3] == "download" &&
                    segments[4] == tag && segments[5] == name
            } ?: return@mapNotNull null
        val size = asset.optLong("size", -1L)
        if (size !in 1L..(100L * 1024L * 1024L)) return@mapNotNull null
        val digest = asset.optString("digest").trim().lowercase()
            .removePrefix("sha256:")
        if (!digest.matches(Regex("[0-9a-f]{64}"))) return@mapNotNull null
        EchoReleaseAsset(tag, name, url.toString(), size, digest)
    }.distinctBy { it.downloadUrl }
}
