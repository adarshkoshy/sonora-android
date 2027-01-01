package org.sonora.android

import android.content.Intent
import android.net.Uri

internal sealed interface MornyeAuthCallback {
    val state: String

    data class SessionGrant(
        override val state: String,
        val grant: String,
    ) : MornyeAuthCallback

    data class OAuthCode(
        override val state: String,
        val code: String,
    ) : MornyeAuthCallback
}

/** Strict parser for the two callback routes registered by Sonora's Android host. */
internal object MornyeAuthCallbackParser {
    fun parse(intent: Intent?): MornyeAuthCallback? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        if (uri.scheme != "mornye" || uri.userInfo != null || uri.port != -1 ||
            uri.fragment != null || (uri.path.orEmpty().isNotEmpty() && uri.path != "/")) return null

        val state = uri.getQueryParameters("state").singleOrNull()
            ?.takeIf { it.isNotBlank() && it.length <= 512 } ?: return null

        return when (uri.host) {
            "session-grant" -> {
                val names = uri.queryParameterNames
                if (names !in setOf(setOf("state", "grant"), setOf("state", "grant", "cb_version"))) return null
                if ("cb_version" in names && uri.getQueryParameters("cb_version").singleOrNull() != "v2grant") return null
                val grant = uri.getQueryParameters("grant").singleOrNull()
                    ?.takeIf { it.isNotBlank() && it.length <= 8192 } ?: return null
                MornyeAuthCallback.SessionGrant(state, grant)
            }
            "callback", "spotify-callback" -> {
                if (uri.queryParameterNames != setOf("state", "code")) return null
                val code = uri.getQueryParameters("code").singleOrNull()
                    ?.takeIf { it.isNotBlank() && it.length <= 8192 } ?: return null
                MornyeAuthCallback.OAuthCode(state, code)
            }
            else -> null
        }
    }
}
