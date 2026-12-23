package org.sonora.android.echo

/**
 * Sonora-owned normalized metadata. Echo identifiers are namespaced by providerId so they
 * cannot collide with MediaStore's numeric local-track IDs.
 */
data class EchoRemoteTrack(
    val providerId: String,
    val trackId: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationMs: Long?,
    val artworkUrl: String?,
    val isPlayable: Boolean = true
) {
    val stableId: String
        get() = "echo:$providerId:$trackId"
}

/** Stream container types exposed by the legacy Echo Android extension contract. */
enum class EchoSourceKind {
    PROGRESSIVE,
    HLS,
    DASH
}

/**
 * The subset of Echo's NetworkRequest needed by Sonora's first HTTP playback adapter.
 * Keep this model independent of Echo's implementation classes and serialization runtime.
 */
data class EchoHttpRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val method: String = "GET",
    val bodyBase64: String? = null
)

/** Normalized HTTP source returned by an Echo-compatible provider. */
data class EchoHttpSource(
    val request: EchoHttpRequest,
    val kind: EchoSourceKind,
    val quality: Int = 0,
    val title: String? = null,
    val isLive: Boolean = false,
    val isVideo: Boolean = false
)

/**
 * A validated candidate for a single track. Request headers stay attached to this candidate;
 * callers must not copy them into a global player/network configuration.
 */
data class EchoStreamCandidate(
    val trackStableId: String,
    val sourceId: String,
    val url: String,
    val headers: Map<String, String>,
    val allowedHosts: Set<String>,
    val method: String,
    val bodyBase64: String?,
    val kind: EchoSourceKind,
    val quality: Int,
    val title: String?,
    val isLive: Boolean,
    val isVideo: Boolean
)
