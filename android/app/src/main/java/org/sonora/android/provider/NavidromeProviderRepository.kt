package org.sonora.android.provider

import android.content.Context
import android.net.Uri

/**
 * Coordinates non-secret account metadata and Keystore-encrypted API keys.
 * The returned client keeps the decrypted key in memory only for its lifetime.
 */
class NavidromeProviderRepository(context: Context) {
    private val accounts = ProviderAccountStore(context.applicationContext)
    private val secrets = ProviderSecretStore(context.applicationContext)

    fun connect(account: ProviderAccount, apiKey: String) {
        require(normalizeNavidromeBaseUrl(account.baseUrl) != null)
        require(apiKey.isNotBlank())
        secrets.put(account.id, apiKey)
        try {
            accounts.save(account)
        } catch (error: Exception) {
            secrets.remove(account.id)
            throw error
        }
    }

    fun client(accountId: String): NavidromeClient? {
        val account = accounts.get(accountId) ?: return null
        val apiKey = secrets.get(accountId) ?: return null
        return NavidromeClient(account, apiKey)
    }

    /** Resolves an opaque queue URI without exposing credentials in the saved MediaItem. */
    fun streamRequest(opaqueUri: Uri): ProviderStreamRequest? {
        if (opaqueUri.scheme != ProviderStreamRequestFactory.URI_SCHEME) return null
        val segments = opaqueUri.pathSegments
        if (segments.size != 2) return null
        val account = accounts.get(segments[0]) ?: return null
        val apiKey = secrets.get(account.id) ?: return null
        return ProviderStreamRequestFactory.create(opaqueUri, account.baseUrl, apiKey)
    }

    fun disconnect(accountId: String) {
        secrets.remove(accountId)
        accounts.remove(accountId)
    }

    fun allAccounts(): List<ProviderAccount> = accounts.all()

    fun connectedAccounts(): List<ProviderAccount> =
        accounts.all().filter { secrets.get(it.id) != null }
}
