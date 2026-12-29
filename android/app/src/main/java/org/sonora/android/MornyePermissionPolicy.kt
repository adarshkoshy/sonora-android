package org.sonora.android

import android.content.Context
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

/**
 * Sonora's deliberately small extension capability boundary.
 *
 * Mornye manifest permissions are treated as untrusted declarations. A permission is
 * never granted because it appears in a manifest; an explicit user grant is required.
 * Unknown permission identifiers remain visible to review code but cannot be granted.
 */
internal enum class MornyeCapability(
    val permissionId: String,
    val title: String,
    val description: String
) {
    CATALOG_READ(
        "catalog.read",
        "Read public catalog metadata",
        "Read metadata exposed by Sonora's public catalog."
    ),
    NETWORK_REQUEST(
        "network.request",
        "Make network requests",
        "Contact remote services through a future restricted network adapter."
    ),
    PLAYBACK_CONTROL(
        "playback.control",
        "Control playback",
        "Request playback actions through Sonora's future playback adapter."
    ),
    STORAGE(
        "storage",
        "Persistent extension storage",
        "Read and write persistent data isolated to this extension."
    ),
    FILE(
        "file",
        "Sandboxed extension files",
        "Read and write files inside this extension's private data directory and host-approved download staging."
    );

    companion object {
        fun fromPermissionId(value: String): MornyeCapability? =
            entries.firstOrNull { it.permissionId == value }
    }
}

internal data class MornyePermissionRequest(
    val id: String,
    val required: Boolean,
    val description: String?,
    val supportedCapability: MornyeCapability?,
    val allowedHosts: List<String> = emptyList()
)

internal data class MornyePermissionReview(
    val requests: List<MornyePermissionRequest>
) {
    val unsupported: List<MornyePermissionRequest>
        get() = requests.filter { it.supportedCapability == null }

    val required: List<MornyePermissionRequest>
        get() = requests.filter { it.required }

    val optional: List<MornyePermissionRequest>
        get() = requests.filterNot { it.required }
}

/** Pure URL gate used by the host bridge; it authorizes but never opens a connection. */
internal object MornyeNetworkPolicy {
    fun isUrlAllowed(address: String, allowedHosts: Set<String>): Boolean {
        val uri = runCatching { URI(address) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.rawUserInfo != null) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host?.trimEnd('.')?.lowercase() ?: return false
        if (host.isBlank() || host == "localhost" || !host.contains('.')) return false
        if (host.matches(Regex("[0-9.]+")) || host.startsWith("[") || host.endsWith(".local")) return false
        return allowedHosts.any { raw ->
            val allowed = raw.trim().trimEnd('.').lowercase()
            allowed == "*" ||
                allowed == host ||
                (allowed.startsWith("*.") &&
                    host.length > allowed.length - 1 &&
                    host.endsWith(allowed.substring(1)))
        }
    }
}

internal object MornyePermissionPolicy {
    private const val PREFERENCES = "sonora_extension_permissions"

    /**
     * Accepts the common Mornye-style string or object permission declarations.
     * Both explicit required/optional arrays and a combined permissions array are read.
     */
    fun parseManifest(manifest: JSONObject): MornyePermissionReview {
        val requests = linkedMapOf<String, MornyePermissionRequest>()

        fun collect(array: JSONArray?, required: Boolean) {
            if (array == null) return
            for (index in 0 until array.length()) {
                val value = array.opt(index)
                val id: String
                val description: String?
                when (value) {
                    is String -> {
                        id = value.trim()
                        description = null
                    }
                    is JSONObject -> {
                        id = value.optString("id")
                            .ifBlank { value.optString("name") }
                            .ifBlank { value.optString("permission") }
                            .trim()
                        description = value.optString("description").takeIf { it.isNotBlank() }
                    }
                    else -> continue
                }
                if (id.isBlank()) continue
                val existing = requests[id]
                requests[id] = MornyePermissionRequest(
                    id = id,
                    required = required || existing?.required == true,
                    description = description ?: existing?.description,
                    supportedCapability = MornyeCapability.fromPermissionId(id)
                )
            }
        }

        collect(manifest.optJSONArray("permissions"), required = false)
        collect(manifest.optJSONArray("required_permissions"), required = true)
        collect(manifest.optJSONArray("requiredPermissions"), required = true)
        collect(manifest.optJSONArray("optional_permissions"), required = false)
        collect(manifest.optJSONArray("optionalPermissions"), required = false)

        // Mornye's actual manifest contract uses a permissions object:
        // { network: ["api.example"], storage: true, file: true, allowHttp: false }.
        manifest.optJSONObject("permissions")?.let { permissions ->
            val hosts = permissions.optJSONArray("network")?.let { array ->
                (0 until array.length()).mapNotNull { array.optString(it).trim().takeIf(String::isNotBlank) }
            }.orEmpty()
            if (hosts.isNotEmpty()) {
                val safeHostList = hosts.all(::isValidNetworkPermissionHost)
                requests["network.request"] = MornyePermissionRequest(
                    id = "network.request",
                    required = false,
                    description = if (safeHostList) {
                        if (hosts.any { it.trim() == "*" }) {
                            "Network access to any public host; Mornye still blocks private/local targets and unsafe redirects."
                        } else "Network access restricted to: ${hosts.joinToString()}"
                    } else "Invalid network host declaration; access remains blocked.",
                    supportedCapability = MornyeCapability.NETWORK_REQUEST.takeIf { safeHostList },
                    allowedHosts = hosts
                )
            }
            if (permissions.optBoolean("storage", false)) {
                requests["storage"] = MornyePermissionRequest(
                    "storage", false,
                    "Persistent key/value storage is isolated to this extension by the native Mornye runtime.",
                    MornyeCapability.STORAGE
                )
            }
            if (permissions.optBoolean("file", false)) {
                requests["file"] = MornyePermissionRequest(
                    "file", false,
                    "File access is sandboxed to this extension's private data directory; host-approved download staging is separately constrained.",
                    MornyeCapability.FILE
                )
            }
            if (permissions.optBoolean("allowHttp", false)) {
                requests["allowHttp"] = MornyePermissionRequest(
                    "allowHttp", false,
                    "This package requests plain HTTP. Sonora keeps this compatibility permission blocked until the user-facing review can explain and separately approve it.",
                    null
                )
            }
        }

        manifest.optJSONObject("permissions")?.let { permissions ->
            for (key in permissions.keys()) {
                if (key !in setOf("network", "storage", "file", "allowHttp") && permissions.opt(key) != false) {
                    requests[key] = MornyePermissionRequest(key, true, "Unknown permission", null)
                }
            }
            require(!permissions.has("network") || permissions.optJSONArray("network") != null) {
                "Invalid network permission list"
            }
        }
        return MornyePermissionReview(requests.values.toList())
    }

    fun isGranted(context: Context, extensionId: String, permissionId: String): Boolean {
        val capability = MornyeCapability.fromPermissionId(permissionId) ?: return false
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getBoolean(grantKey(extensionId, capability), false)
    }

    /** Persist only known capabilities; unknown permission IDs are always denied. */
    fun setGranted(
        context: Context,
        extensionId: String,
        permissionId: String,
        granted: Boolean
    ): Boolean {
        require(extensionId.isNotBlank()) { "Extension identifier is required." }
        val capability = MornyeCapability.fromPermissionId(permissionId) ?: return false
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(grantKey(extensionId, capability), granted)
            .apply()
        return true
    }

    /** Every future host operation must call this; default is deny. */
    fun isOperationAllowed(
        context: Context,
        extensionId: String,
        permissionId: String
    ): Boolean = isGranted(context, extensionId, permissionId)

    fun setNetworkHosts(context: Context, extensionId: String, hosts: List<String>) {
        val safeHosts = hosts.map { it.trim().trimEnd('.').lowercase() }
            .filter(::isValidNetworkPermissionHost)
            .toSet()
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putStringSet("hosts:$extensionId", safeHosts)
            .apply()
    }

    fun isNetworkHostAllowed(context: Context, extensionId: String, host: String): Boolean {
        if (!isGranted(context, extensionId, MornyeCapability.NETWORK_REQUEST.permissionId)) return false
        val allowed = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getStringSet("hosts:$extensionId", emptySet()).orEmpty()
        val normalized = host.trim().trimEnd('.').lowercase()
        return normalized.isNotBlank() && allowed.any { raw ->
            val pattern = raw.trim().trimEnd('.').lowercase()
            pattern == "*" ||
                pattern == normalized ||
                (pattern.startsWith("*.") &&
                    normalized.length > pattern.length - 1 &&
                    normalized.endsWith(pattern.substring(1)))
        }
    }

    /** HTTPS-only URL authorization for the future network bridge; performs no request. */
    fun isNetworkUrlAllowed(context: Context, extensionId: String, address: String): Boolean {
        if (!isGranted(context, extensionId, MornyeCapability.NETWORK_REQUEST.permissionId)) return false
        val allowed = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getStringSet("hosts:$extensionId", emptySet()).orEmpty()
        return MornyeNetworkPolicy.isUrlAllowed(address, allowed)
    }

    /** Replace all grants from a review, revoking permissions omitted or no longer supported. */
    fun replaceGrants(
        context: Context,
        extensionId: String,
        review: MornyePermissionReview,
        requestedGrants: Map<String, Boolean>
    ) {
        revokeAll(context, extensionId)
        review.requests.forEach { request ->
            val capability = request.supportedCapability ?: return@forEach
            val granted = requestedGrants[request.id] == true
            setGranted(context, extensionId, request.id, granted)
            if (capability == MornyeCapability.NETWORK_REQUEST && granted) {
                setNetworkHosts(context, extensionId, request.allowedHosts)
            }
        }
    }

    fun revokeAll(context: Context, extensionId: String) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val editor = preferences.edit()
        MornyeCapability.entries.forEach { editor.remove(grantKey(extensionId, it)) }
        editor.remove("hosts:$extensionId")
        editor.apply()
    }

    private fun isValidNetworkPermissionHost(value: String): Boolean {
        val host = value.trim().trimEnd('.').lowercase()
        if (host == "*") return true
        val suffix = if (host.startsWith("*.")) host.substring(2) else host
        if (suffix.isBlank() || suffix.contains('*') || !suffix.contains('.')) return false
        if (suffix.startsWith('.') || suffix.endsWith('.') ||
            suffix.matches(Regex("[0-9.]+")) || suffix == "localhost" ||
            suffix.endsWith(".local") || suffix.contains('/') || suffix.contains(':')
        ) return false
        return suffix.split('.').all { label ->
            label.isNotEmpty() && label.length <= 63 &&
                label.first().isLetterOrDigit() && label.last().isLetterOrDigit() &&
                label.all { it.isLetterOrDigit() || it == '-' }
        }
    }

    private fun grantKey(extensionId: String, capability: MornyeCapability): String =
        "grant:$extensionId:${capability.permissionId}"
}
