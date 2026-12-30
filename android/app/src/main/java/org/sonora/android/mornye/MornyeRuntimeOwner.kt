package org.sonora.android.mornye

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

/**
 * Android lifecycle owner for the generated UniFFI Mornye bridge.
 *
 * The host supplies the extension-storage master key through a Keystore-backed
 * provider. This class deliberately does not persist, log, or derive that key.
 */
fun interface MornyeMasterKeyProvider {
    suspend fun getOrCreateMasterKey(): String
}

class MornyeRuntimeOwner private constructor(
    private val bridge: MornyeRuntimeBridge,
) : Closeable {

    suspend fun installPackage(packagePath: String): String =
        withContext(Dispatchers.IO) { bridge.installPackage(packagePath) }

    suspend fun setEnabled(extensionId: String, enabled: Boolean) =
        withContext(Dispatchers.IO) { bridge.setEnabled(extensionId, enabled) }

    suspend fun downloadProvidersJson(priorityOrder: List<String>): String =
        withContext(Dispatchers.IO) { bridge.downloadProvidersJson(priorityOrder) }

    suspend fun invokeDownloadJson(requestJson: String): String =
        bridge.invokeDownloadJson(requestJson)

    suspend fun executeDownloadJson(
        priorityOrder: List<String>,
        preferenceJson: String,
        trackId: String,
        itemId: String,
        stagingRoot: String,
    ): String = bridge.executeDownloadJson(
        priorityOrder,
        preferenceJson,
        trackId,
        itemId,
        stagingRoot,
    )

    suspend fun pendingExtensionAuthJson(extensionId: String): String =
        withContext(Dispatchers.IO) { bridge.pendingExtensionAuthJson(extensionId) }

    suspend fun consumeExtensionCallbackState(state: String): String =
        withContext(Dispatchers.IO) { bridge.consumeExtensionCallbackState(state) }

    suspend fun resolveExtensionCallbackState(state: String): String =
        withContext(Dispatchers.IO) { bridge.resolveExtensionCallbackState(state) }

    suspend fun invokeExtensionAction(extensionId: String, action: String) {
        withContext(Dispatchers.IO) { bridge.invokeExtensionAction(extensionId, action) }
    }

    suspend fun completeExtensionSessionGrant(extensionId: String, grant: String) {
        withContext(Dispatchers.IO) { bridge.completeExtensionSessionGrant(extensionId, grant) }
    }

    suspend fun setExtensionAuthCode(extensionId: String, code: String) {
        withContext(Dispatchers.IO) { bridge.setExtensionAuthCode(extensionId, code) }
    }

    suspend fun installedExtensionsJson(): String =
        withContext(Dispatchers.IO) { bridge.installedExtensionsJson() }

    suspend fun searchMetadataProvidersJson(
        query: String,
        limit: Long = 20,
        includeExtensions: Boolean = true,
        itemId: String,
        timeoutMs: ULong = 30_000u,
    ): String = withContext(Dispatchers.IO) {
        bridge.searchMetadataProvidersJson(query, limit, includeExtensions, itemId, timeoutMs)
    }

    suspend fun enabledLyricsProvidersJson(): String =
        withContext(Dispatchers.IO) { bridge.enabledLyricsProvidersJson() }

    suspend fun lyricsFromExtensionJson(
        extensionId: String,
        spotifyId: String,
        track: String,
        artist: String,
        durationMs: Long,
    ): String = withContext(Dispatchers.IO) {
        bridge.lyricsFromExtensionJson(extensionId, spotifyId, track, artist, durationMs)
    }

    suspend fun providerCallJson(
        extensionId: String,
        method: String,
        argumentsJson: String,
        timeoutMs: ULong = 30_000u,
    ): String = withContext(Dispatchers.IO) {
        bridge.providerCallJson(extensionId, method, argumentsJson, timeoutMs)
    }

    suspend fun downloadProgressJson(): String =
        withContext(Dispatchers.IO) { bridge.downloadProgressJson() }

    suspend fun waitDownloadProgressDelta(since: Long, timeoutMs: Long): String =
        withContext(Dispatchers.IO) {
            bridge.waitDownloadProgressDelta(since, timeoutMs)
        }

    suspend fun cancelDownload(itemId: String) {
        withContext(Dispatchers.IO) { bridge.cancelDownload(itemId) }
    }

    override fun close() {
        bridge.shutdown()
    }

    companion object {
        // Compatibility contract version of the embedded Mornye runtime, not Sonora's app version.
        // Keep this aligned with the Mornye dependency revision and its supported runtime features.
        const val COMPATIBILITY_VERSION = "5.6.1"

        suspend fun create(
            context: Context,
            masterKeyProvider: MornyeMasterKeyProvider = AndroidKeystoreMornyeMasterKeyProvider(context),
            resolutionTimeoutMs: ULong = 30_000u,
        ): MornyeRuntimeOwner {
            val appContext = context.applicationContext
            val masterKey = masterKeyProvider.getOrCreateMasterKey()
            require(masterKey.isNotBlank()) { "Mornye master key must not be blank" }

            return withContext(Dispatchers.IO) {
                val sourceDirectory = File(appContext.filesDir, "mornye/extensions")
                    .apply { mkdirs() }
                val dataDirectory = File(appContext.noBackupFilesDir, "mornye")
                    .apply { mkdirs() }
                MornyeRuntimeOwner(
                    MornyeRuntimeBridge(
                        sourceDirectory.absolutePath,
                        dataDirectory.absolutePath,
                        masterKey,
                        COMPATIBILITY_VERSION,
                        resolutionTimeoutMs,
                    ),
                )
            }
        }
    }
}
