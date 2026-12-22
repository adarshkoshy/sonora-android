package org.sonora.android

import android.content.Context

/**
 * Boundary between a future extension runtime and Sonora-owned services.
 *
 * This implementation only authorizes requests. It deliberately has no evaluator,
 * class loader, WebView, JavaScript engine, filesystem bridge, or network client.
 */
internal interface MornyeHostAdapter {
    fun authorizeCapability(extensionId: String, permissionId: String): Boolean
    fun authorizeNetworkUrl(extensionId: String, address: String): Boolean
}

internal class PolicyEnforcingMornyeHostAdapter(
    private val context: Context
) : MornyeHostAdapter {
    override fun authorizeCapability(extensionId: String, permissionId: String): Boolean =
        MornyePermissionPolicy.isOperationAllowed(context, extensionId, permissionId)

    override fun authorizeNetworkUrl(extensionId: String, address: String): Boolean =
        MornyePermissionPolicy.isNetworkUrlAllowed(context, extensionId, address)
}

/**
 * Runtime lifecycle remains disabled until a reviewed sandbox and protocol exist.
 * A verified ZIP is data, not executable authority.
 */
internal object MornyeRuntimeAdapter {
    val isExecutionEnabled: Boolean = false

    fun requireExecutionDisabled() {
        check(!isExecutionEnabled) {
            "Mornye extension execution is not enabled in this Sonora build."
        }
    }

    fun createHostAdapter(context: Context): MornyeHostAdapter =
        PolicyEnforcingMornyeHostAdapter(context.applicationContext)
}
