package org.sonora.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SonoraAccountUiState(
    val user: SonoraAccount? = null,
    val devices: List<SonoraDevice> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

/**
 * UI-neutral account state holder. Existing screens can observe state and call
 * its methods without owning credentials or performing network work themselves.
 */
class SonoraAccountViewModel(application: Application) : AndroidViewModel(application) {
    private val api = SonoraApiClient(application.applicationContext)
    private val mutableState = MutableStateFlow(SonoraAccountUiState())
    val state: StateFlow<SonoraAccountUiState> = mutableState.asStateFlow()

    init {
        if (api.hasSession()) refreshAccount()
    }

    fun signIn(email: String, password: String) = perform {
        val session = api.login(email, password)
        mutableState.value = mutableState.value.copy(user = session.user)
        refreshDevicesInternal()
    }

    fun register(email: String, password: String, displayName: String? = null) = perform {
        val session = api.register(email, password, displayName)
        mutableState.value = mutableState.value.copy(user = session.user)
        refreshDevicesInternal()
    }

    fun refreshAccount() = perform {
        val user = api.currentAccount()
        mutableState.value = mutableState.value.copy(user = user)
        refreshDevicesInternal()
    }

    fun refreshDevices() = perform { refreshDevicesInternal() }

    fun registerCurrentDevice() = perform {
        api.registerThisDevice()
        refreshDevicesInternal()
    }

    fun revokeDevice(deviceId: String) = perform {
        api.revokeDevice(deviceId)
        refreshDevicesInternal()
    }

    fun signOut() = perform {
        api.logout()
        mutableState.value = SonoraAccountUiState()
    }

    fun hasStoredSession(): Boolean = api.hasSession()

    private suspend fun refreshDevicesInternal() {
        mutableState.value = mutableState.value.copy(devices = api.devices())
    }

    private fun perform(action: suspend () -> Unit) {
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(loading = true, error = null)
            try {
                action()
            } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                mutableState.value = mutableState.value.copy(
                    error = failure.message ?: "Sonora account request failed"
                )
            } finally {
                mutableState.value = mutableState.value.copy(loading = false)
            }
        }
    }
}
