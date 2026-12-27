package org.sonora.android.provider

import android.content.Context
import org.json.JSONObject

/** Persists non-secret account metadata separately from the encrypted API-key store. */
class ProviderAccountStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    fun save(account: ProviderAccount) {
        require(account.id.isNotBlank() && account.displayName.isNotBlank())
        require(normalizeNavidromeBaseUrl(account.baseUrl) != null) {
            "Provider server must use HTTPS"
        }
        val value = JSONObject().apply {
            put("id", account.id)
            put("displayName", account.displayName)
            put("baseUrl", normalizeNavidromeBaseUrl(account.baseUrl))
            put("username", account.username.orEmpty())
        }
        check(preferences.edit().putString(account.id, value.toString()).commit())
    }

    @Synchronized
    fun get(accountId: String): ProviderAccount? = runCatching {
        val value = preferences.getString(accountId, null)?.let(::JSONObject) ?: return null
        ProviderAccount(
            id = value.getString("id"),
            displayName = value.getString("displayName"),
            baseUrl = value.getString("baseUrl"),
            username = value.optString("username").takeIf(String::isNotBlank)
        )
    }.getOrNull()

    @Synchronized
    fun all(): List<ProviderAccount> = preferences.all.keys.mapNotNull(::get)

    @Synchronized
    fun remove(accountId: String) {
        preferences.edit().remove(accountId).commit()
    }

    private companion object {
        const val PREFERENCES = "sonora_provider_accounts"
    }
}
