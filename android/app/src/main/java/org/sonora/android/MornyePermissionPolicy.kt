package org.sonora.android

import android.content.Context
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
    val supportedCapability: MornyeCapability?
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

    fun revokeAll(context: Context, extensionId: String) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val editor = preferences.edit()
        MornyeCapability.entries.forEach { editor.remove(grantKey(extensionId, it)) }
        editor.apply()
    }

    private fun grantKey(extensionId: String, capability: MornyeCapability): String =
        "grant:$extensionId:${capability.permissionId}"
}
