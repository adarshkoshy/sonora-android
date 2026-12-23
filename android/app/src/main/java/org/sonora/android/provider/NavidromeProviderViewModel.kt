package org.sonora.android.provider

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NavidromeProviderUiState(
    val accounts: List<NavidromeAccountSnapshot> = emptyList(),
    val isWorking: Boolean = false,
    val errorMessage: String? = null,
    val lastMessage: String? = null
)

/**
 * Lifecycle-aware, presentation-neutral state contract for provider Settings.
 * Compose ownership remains with the design team; this class exposes only state
 * and operations and contains no UI dependencies.
 */
class NavidromeProviderViewModel(application: Application) : AndroidViewModel(application) {
    private val manager = NavidromeProviderAccountManager(application)
    private val mutableState = MutableStateFlow(
        NavidromeProviderUiState(accounts = manager.accounts())
    )
    val state: StateFlow<NavidromeProviderUiState> = mutableState.asStateFlow()

    fun connect(baseUrl: String, username: String, apiKey: String, displayName: String = username) {
        if (mutableState.value.isWorking) return
        mutableState.value = mutableState.value.copy(isWorking = true, errorMessage = null, lastMessage = null)
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    manager.connect(baseUrl, username, apiKey, displayName)
                }
                when (result) {
                    is ProviderAccountOperation.Connected -> {
                        val accounts = mutableState.value.accounts
                            .filterNot { it.account.id == result.snapshot.account.id } + result.snapshot
                        mutableState.value = mutableState.value.copy(
                            accounts = accounts,
                            lastMessage = "Provider connected and credentials saved securely."
                        )
                    }
                    is ProviderAccountOperation.Failed -> mutableState.value = mutableState.value.copy(
                        errorMessage = result.message
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(errorMessage = error.message ?: "Provider connection failed.")
            } finally {
                mutableState.value = mutableState.value.copy(isWorking = false)
            }
        }
    }

    fun refresh(accountId: String) {
        if (mutableState.value.isWorking) return
        mutableState.value = mutableState.value.copy(isWorking = true, errorMessage = null, lastMessage = null)
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { manager.refresh(accountId) }
                when (result) {
                    is ProviderAccountOperation.Connected -> {
                        val current = mutableState.value.accounts
                        val refreshed = current.map {
                            if (it.account.id == accountId) result.snapshot else it
                        }
                        mutableState.value = mutableState.value.copy(
                            accounts = refreshed,
                            lastMessage = "Provider connection verified."
                        )
                    }
                    is ProviderAccountOperation.Failed -> {
                        val accounts = mutableState.value.accounts.map {
                            if (it.account.id == accountId) it.copy(
                                connectionState = ProviderConnectionState.NOT_VERIFIED,
                                lastCheckError = result.message
                            ) else it
                        }
                        mutableState.value = mutableState.value.copy(
                            accounts = accounts,
                            errorMessage = result.message
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(errorMessage = error.message ?: "Provider refresh failed.")
            } finally {
                mutableState.value = mutableState.value.copy(isWorking = false)
            }
        }
    }

    fun disconnect(accountId: String) {
        if (mutableState.value.isWorking) return
        mutableState.value = mutableState.value.copy(isWorking = true, errorMessage = null, lastMessage = null)
        viewModelScope.launch {
            var operationError: Exception? = null
            try {
                try {
                    withContext(Dispatchers.IO) { manager.disconnect(accountId) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    operationError = error
                }

                try {
                    val accounts = withContext(Dispatchers.IO) { manager.accounts() }
                    mutableState.value = mutableState.value.copy(
                        accounts = accounts,
                        errorMessage = operationError?.message,
                        lastMessage = if (operationError == null) "Provider disconnected." else null
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    mutableState.value = mutableState.value.copy(
                        errorMessage = error.message ?: operationError?.message ?: "Could not reload provider accounts.",
                        lastMessage = null
                    )
                }
            } finally {
                // This outer finally also runs when disconnect itself is cancelled,
                // before the account-reload step can begin.
                mutableState.value = mutableState.value.copy(isWorking = false)
            }
        }
    }

    fun reload() {
        if (mutableState.value.isWorking) return
        viewModelScope.launch {
            val accounts = withContext(Dispatchers.IO) { manager.accounts() }
            mutableState.value = mutableState.value.copy(accounts = accounts, errorMessage = null)
        }
    }

    fun clearMessages() {
        mutableState.value = mutableState.value.copy(errorMessage = null, lastMessage = null)
    }
}
