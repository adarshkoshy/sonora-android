package org.sonora.android.mornye

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MornyeDownloadStatus {
    QUEUED, PREPARING, DOWNLOADING, SAVING, COMPLETED, FAILED, CANCEL_REQUESTED, CANCELLED
}

data class MornyeDownloadState(
    val id: String,
    val trackId: String,
    val title: String,
    val status: MornyeDownloadStatus,
    val progress: Int = 0,
    val message: String = "",
    val providerName: String? = null,
    val qualityLabel: String? = null,
    val usedFallback: Boolean = false,
)

object MornyeDownloadStateRepository {
    private val mutableDownloads = MutableStateFlow<List<MornyeDownloadState>>(emptyList())
    val downloads: StateFlow<List<MornyeDownloadState>> = mutableDownloads.asStateFlow()

    @Synchronized
    fun enqueue(state: MornyeDownloadState) {
        mutableDownloads.value = (mutableDownloads.value.filterNot { it.id == state.id } + state)
    }

    @Synchronized
    fun update(id: String, transform: (MornyeDownloadState) -> MornyeDownloadState) {
        mutableDownloads.value = mutableDownloads.value.map { if (it.id == id) transform(it) else it }
    }

    @Synchronized
    fun removeTerminal(keepMostRecent: Int = 50) {
        val active = mutableDownloads.value.filter {
            it.status !in setOf(MornyeDownloadStatus.COMPLETED, MornyeDownloadStatus.FAILED, MornyeDownloadStatus.CANCELLED)
        }
        val terminal = mutableDownloads.value.filterNot { it in active }.takeLast(keepMostRecent)
        mutableDownloads.value = active + terminal
    }
}
