package org.sonora.android.mornye

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.util.UUID

/**
 * Stable Android entry point for a ViewModel or future download UI.
 *
 * This facade deliberately contains no UI state. The foreground service owns
 * runtime execution, progress notifications, cancellation and publication.
 */
object MornyeDownloadCommands {
    data class Request(
        val trackId: String,
        val qualityId: String,
        val priorityOrder: List<String>,
        val requestId: String = UUID.randomUUID().toString(),
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val providerId: String? = null,
        val fileName: String? = null,
    ) {
        init {
            require(trackId.isNotBlank()) { "Track ID must not be blank" }
            require(qualityId.isNotBlank()) { "Quality ID must not be blank" }
            require(requestId.isNotBlank()) { "Request ID must not be blank" }
            require(priorityOrder.isNotEmpty()) { "At least one provider must be eligible" }
            require(priorityOrder.all(String::isNotBlank)) { "Provider IDs must not be blank" }
            require(priorityOrder.distinct().size == priorityOrder.size) { "Provider priority must not contain duplicates" }
        }
    }

    fun enqueue(context: Context, request: Request) {
        MornyeDownloadStateRepository.initialize(context)
        MornyeDownloadQueueStore.enqueue(context, request)
        val intent = Intent(context, MornyeDownloadService::class.java).apply {
            action = MornyeDownloadService.ACTION_DOWNLOAD
            putExtra(MornyeDownloadService.EXTRA_ITEM_ID, request.requestId)
            putExtra(MornyeDownloadService.EXTRA_TRACK_ID, request.trackId)
            putExtra(MornyeDownloadService.EXTRA_QUALITY_ID, request.qualityId)
            putExtra(MornyeDownloadService.EXTRA_PROVIDER_ID, request.providerId)
            putStringArrayListExtra(
                MornyeDownloadService.EXTRA_PRIORITY_ORDER,
                ArrayList(request.priorityOrder),
            )
            putExtra(MornyeDownloadService.EXTRA_TITLE, request.title)
            putExtra(MornyeDownloadService.EXTRA_ARTIST, request.artist)
            putExtra(MornyeDownloadService.EXTRA_ALBUM, request.album)
            putExtra(MornyeDownloadService.EXTRA_FILE_NAME, request.fileName)
        }
        MornyeDownloadStateRepository.enqueue(
            MornyeDownloadState(
                id = request.requestId,
                trackId = request.trackId,
                title = request.title,
                status = MornyeDownloadStatus.QUEUED,
                message = "Waiting in download queue",
            )
        )
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (error: RuntimeException) {
            MornyeDownloadStateRepository.update(request.requestId) {
                it.copy(status = MornyeDownloadStatus.FAILED, message = error.message ?: "Could not start download service")
            }
            throw error
        }
    }

    fun resume(context: Context) {
        MornyeDownloadStateRepository.initialize(context)
        if (MornyeDownloadQueueStore.load(context).isEmpty()) return
        val intent = Intent(context, MornyeDownloadService::class.java).apply {
            action = MornyeDownloadService.ACTION_RESUME
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun cancel(context: Context, requestId: String? = null) {
        val intent = Intent(context, MornyeDownloadService::class.java).apply {
            action = MornyeDownloadService.ACTION_CANCEL
            putExtra(MornyeDownloadService.EXTRA_ITEM_ID, requestId)
        }
        context.startService(intent)
    }
}
