package org.sonora.android.provider

import android.content.Context
import java.util.UUID
import kotlinx.coroutines.CancellationException

/** Public, credential-free snapshot for the Settings/provider-management surface. */
data class NavidromeAccountSnapshot(
    val account: ProviderAccount,
    val serverInfo: ProviderServerInfo?,
    val connectionState: ProviderConnectionState,
    val lastCheckError: String? = null
)

enum class ProviderConnectionState { CONNECTED, CREDENTIALS_UNAVAILABLE, NOT_VERIFIED }

sealed class ProviderAccountOperation {
    data class Connected(val snapshot: NavidromeAccountSnapshot) : ProviderAccountOperation()
    data class Failed(val message: String) : ProviderAccountOperation()
}

/**
 * Owns the provider account lifecycle. A credential is only persisted after a
 * successful authenticated ping; server capability discovery is best-effort.
 */
class NavidromeProviderAccountManager(context: Context) {
    private val repository = NavidromeProviderRepository(context.applicationContext)

    suspend fun connect(
        baseUrl: String,
        username: String,
        apiKey: String,
        displayName: String = username.ifBlank { "Navidrome" }
    ): ProviderAccountOperation {
        val normalized = normalizeNavidromeBaseUrl(baseUrl)
            ?: return ProviderAccountOperation.Failed("Enter a valid HTTPS server URL.")
        if (apiKey.isBlank()) return ProviderAccountOperation.Failed("API key cannot be blank.")

        val existing = repository.connectedAccounts().firstOrNull {
            it.baseUrl.equals(normalized, ignoreCase = true) &&
                it.username.orEmpty().equals(username, ignoreCase = true)
        }
        val account = ProviderAccount(
            id = existing?.id ?: UUID.randomUUID().toString(),
            displayName = displayName.trim().ifBlank { "Navidrome" },
            baseUrl = normalized,
            username = username.trim().ifBlank { null }
        )
        val client = NavidromeClient(account, apiKey)
        return when (val ping = client.ping()) {
            is ProviderResult.Failure -> ProviderAccountOperation.Failed(ping.error.message ?: "Connection failed.")
            is ProviderResult.Success -> {
                val extensions = when (val result = client.discoverExtensions()) {
                    is ProviderResult.Success -> result.value
                    is ProviderResult.Failure -> emptyList()
                }
                val info = ping.value.copy(extensions = extensions)
                try {
                    repository.connect(account, apiKey)
                    ProviderAccountOperation.Connected(
                        NavidromeAccountSnapshot(account, info, ProviderConnectionState.CONNECTED)
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    ProviderAccountOperation.Failed(error.message ?: "Could not securely save this account.")
                }
            }
        }
    }

    fun accounts(): List<NavidromeAccountSnapshot> {
        val stored = repository.allAccounts()
        return stored.map { account ->
            if (repository.client(account.id) == null) {
                NavidromeAccountSnapshot(account, null, ProviderConnectionState.CREDENTIALS_UNAVAILABLE)
            } else {
                NavidromeAccountSnapshot(account, null, ProviderConnectionState.NOT_VERIFIED)
            }
        }
    }

    suspend fun refresh(accountId: String): ProviderAccountOperation {
        val account = repository.allAccounts().firstOrNull { it.id == accountId }
            ?: return ProviderAccountOperation.Failed("Provider account no longer exists.")
        val client = repository.client(accountId)
            ?: return ProviderAccountOperation.Failed("Credentials are unavailable. Reconnect this account.")
        return when (val ping = client.ping()) {
            is ProviderResult.Failure -> ProviderAccountOperation.Failed(ping.error.message ?: "Connection failed.")
            is ProviderResult.Success -> {
                val extensions = when (val result = client.discoverExtensions()) {
                    is ProviderResult.Success -> result.value
                    is ProviderResult.Failure -> emptyList()
                }
                ProviderAccountOperation.Connected(
                    NavidromeAccountSnapshot(account, ping.value.copy(extensions = extensions), ProviderConnectionState.CONNECTED)
                )
            }
        }
    }

    fun disconnect(accountId: String) = repository.disconnect(accountId)
}
