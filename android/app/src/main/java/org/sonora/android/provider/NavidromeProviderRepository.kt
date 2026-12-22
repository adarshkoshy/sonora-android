package org.sonora.android.provider

import android.content.Context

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

    fun disconnect(accountId: String) {
        secrets.remove(accountId)
        accounts.remove(accountId)
    }

    fun connectedAccounts(): List<ProviderAccount> =
        accounts.all().filter { secrets.get(it.id) != null }
}
