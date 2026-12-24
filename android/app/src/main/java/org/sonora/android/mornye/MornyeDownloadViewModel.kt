package org.sonora.android.mornye

import android.content.Context
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow

/**
 * UI-facing state holder. Screen composition and visual design remain owned by
 * the design branch; this ViewModel only exposes service-owned download state.
 */
class MornyeDownloadViewModel : ViewModel() {
    val downloads: StateFlow<List<MornyeDownloadState>> =
        MornyeDownloadStateRepository.downloads

    fun enqueue(context: Context, request: MornyeDownloadCommands.Request) {
        MornyeDownloadCommands.enqueue(context.applicationContext, request)
    }

    fun cancel(context: Context, requestId: String? = null) {
        MornyeDownloadCommands.cancel(context.applicationContext, requestId)
    }

    fun clearFinished() {
        MornyeDownloadStateRepository.removeTerminal(keepMostRecent = 0)
    }
}
