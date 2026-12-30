package org.sonora.android.mornye

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.UUID

/** Dedicated download owner; intentionally separate from Media3 PlaybackService. */
class MornyeDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var runtime: MornyeRuntimeOwner? = null
    private var activeItemId: String? = null
    private var latestStartId: Int = 0
    private var downloadJob: Job? = null
    private val pendingRequests = ArrayDeque<DownloadRequest>()
    private val cancelRequestedItems = mutableSetOf<String>()
    private val cancelSentItems = mutableSetOf<String>()

    override fun onCreate() {
        super.onCreate()
        MornyeDownloadStateRepository.initialize(this)
        val persistedRequests = MornyeDownloadQueueStore.load(this)
        val terminalIds = MornyeDownloadStateRepository.downloads.value
            .filter {
                it.status in setOf(
                    MornyeDownloadStatus.COMPLETED,
                    MornyeDownloadStatus.FAILED,
                    MornyeDownloadStatus.CANCELLED,
                )
            }
            .mapTo(mutableSetOf()) { it.id }
        persistedRequests.filterNot { it.requestId in terminalIds }.forEach { request ->
            if (MornyeDownloadStateRepository.downloads.value.none { it.id == request.requestId }) {
                MornyeDownloadStateRepository.enqueue(
                    MornyeDownloadState(
                        id = request.requestId,
                        trackId = request.trackId,
                        title = request.title,
                        status = MornyeDownloadStatus.QUEUED,
                        message = "Restored from download queue",
                    )
                )
            }
            pendingRequests.addLast(
                DownloadRequest(
                    request.requestId,
                    request.trackId,
                    request.qualityId,
                    request.providerId,
                    request.priorityOrder,
                    request.title,
                    request.artist,
                    request.album,
                    request.fileName,
                )
            )
        }
        terminalIds.forEach { MornyeDownloadQueueStore.remove(this, it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        when (intent?.action) {
            ACTION_CANCEL -> {
                val requestedId = intent.getStringExtra(EXTRA_ITEM_ID)
                val activeId = activeItemId
                if (requestedId != null && requestedId != activeId) {
                    val removed = pendingRequests.removeAll { it.itemId == requestedId }
                    MornyeDownloadQueueStore.remove(this, requestedId)
                    if (removed) {
                        MornyeDownloadStateRepository.update(requestedId) {
                            it.copy(status = MornyeDownloadStatus.CANCELLED, message = "Removed from queue")
                        }
                    }
                    if (downloadJob?.isActive != true && pendingRequests.isNotEmpty()) {
                        startForegroundCompat("Resuming download queue")
                        downloadJob = scope.launch { processQueue(startId) }
                    } else if (downloadJob?.isActive != true && pendingRequests.isEmpty()) {
                        stopSelfResult(startId)
                    }
                } else if (activeId != null) {
                    cancelRequestedItems.add(activeId)
                    MornyeDownloadStateRepository.update(activeId) {
                        it.copy(status = MornyeDownloadStatus.CANCEL_REQUESTED, message = "Cancelling download")
                    }
                    scope.launch { runCatching { runtime?.cancelDownload(activeId) } }
                } else if (downloadJob?.isActive != true) {
                    stopSelfResult(startId)
                }
            }
            ACTION_DOWNLOAD -> {
                val request = DownloadRequest.from(intent)
                if (request == null) {
                    if (downloadJob?.isActive == true) updateNotification("Invalid download request")
                    else finish("Invalid download request", startId)
                    return START_NOT_STICKY
                }
                MornyeDownloadQueueStore.enqueue(this, request.toCommandRequest())
                if (pendingRequests.none { it.itemId == request.itemId } && activeItemId != request.itemId) {
                    pendingRequests.addLast(request)
                }
                if (downloadJob?.isActive == true) {
                    updateNotification("Queued · " + pendingRequests.size + " waiting")
                } else {
                    startForegroundCompat("Preparing download")
                    downloadJob = scope.launch { processQueue(startId) }
                }
            }
            ACTION_RESUME, null -> {
                if (downloadJob?.isActive == true || activeItemId != null) {
                    // The active item is intentionally still present in durable storage.
                    // A launch-time resume request must not stop its running service.
                    updateNotification("Download in progress")
                } else if (pendingRequests.isNotEmpty()) {
                    startForegroundCompat("Resuming download queue")
                    downloadJob = scope.launch { processQueue(startId) }
                } else {
                    stopSelfResult(startId)
                }
            }
            else -> stopSelfResult(startId)
        }
        return START_STICKY
    }

    private suspend fun processQueue(startId: Int) {
        try {
            while (pendingRequests.isNotEmpty()) {
                val request = pendingRequests.removeFirst()
                // Mark the dequeued request active before any suspending or state work.
                // This closes the cancellation race between dequeue and runDownload().
                activeItemId = request.itemId
                MornyeDownloadStateRepository.update(request.itemId) {
                    it.copy(status = MornyeDownloadStatus.PREPARING, message = "Preparing provider")
                }
                updateNotification("Preparing " + request.title.ifBlank { "download" })
                runDownload(request)
            }
            updateNotification("Download queue complete", ongoing = false)
            MornyeDownloadStateRepository.removeTerminal()
        } finally {
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelfResult(latestStartId)
            downloadJob = null
        }
    }

    private suspend fun runDownload(request: DownloadRequest) {
        activeItemId = request.itemId
        var owner: MornyeRuntimeOwner? = null
        try {
            val activeOwner = MornyeRuntimeOwner.create(this)
            owner = activeOwner
            runtime = activeOwner
            if (cancelRequestedItems.remove(request.itemId)) {
                throw CancellationException("Download cancelled before provider start")
            }
            val staging = File(cacheDir, "mornye/staging").apply {
                if (!exists() && !mkdirs()) throw IOException("Cannot create staging directory")
            }
            val preference = JSONObject()
                .put("providerId", request.providerId)
                .put("qualityId", request.qualityId)
                .toString()
            MornyeDownloadStateRepository.update(request.itemId) {
                it.copy(status = MornyeDownloadStatus.DOWNLOADING, message = "Starting provider download")
            }
            val resultJson = kotlinx.coroutines.coroutineScope {
                val download = async(Dispatchers.IO) {
                    activeOwner.executeDownloadJson(
                        request.priorityOrder, preference, request.trackId,
                        request.itemId, staging.canonicalPath
                    )
                }
                while (!download.isCompleted) {
                    delay(PROGRESS_INTERVAL_MS)
                    if (request.itemId in cancelRequestedItems && cancelSentItems.add(request.itemId)) {
                        runCatching { activeOwner.cancelDownload(request.itemId) }
                    }
                    val snapshot = runCatching { activeOwner.downloadProgressJson() }.getOrNull()
                    val progress = snapshot?.let {
                        runCatching { MornyeProgressJson.parseSnapshot(it)[request.itemId] }.getOrNull()
                    }
                    if (progress != null && progress.isDownloading) {
                        val percent = (progress.progress * 100).toInt()
                        MornyeDownloadStateRepository.update(request.itemId) {
                            it.copy(status = MornyeDownloadStatus.DOWNLOADING, progress = percent, message = "Downloading")
                        }
                        val speed = if (progress.speedMbps > 0.0) {
                            " · ${"%.1f".format(java.util.Locale.ROOT, progress.speedMbps)} MB/s"
                        } else {
                            ""
                        }
                        val stage = progress.stage.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()
                        updateNotification("Downloading · $percent%$speed$stage")
                    }
                }
                download.await()
            }
            if (request.itemId in cancelRequestedItems ||
                MornyeDownloadStateRepository.downloads.value
                    .firstOrNull { it.id == request.itemId }?.status == MornyeDownloadStatus.CANCEL_REQUESTED
            ) {
                throw CancellationException("Download cancelled before finalization")
            }
            val result = JSONObject(resultJson)
            val stagedPath = result.optString("stagedFile").takeIf(String::isNotBlank)
                ?: throw IOException("Provider returned no staged file")
            val stagedFile = MornyeStagedFileValidator.validate(staging, stagedPath)
            MornyeDownloadStateRepository.update(request.itemId) {
                it.copy(status = MornyeDownloadStatus.SAVING, progress = 100, message = "Saving to Music/Sonora")
            }
            updateNotification("Saving ${request.title}")
            publishToMediaStore(stagedFile, request)
            stagedFile.delete()
            val source = result.optString("providerName", "download provider")
            val quality = result.optString("qualityLabel", request.qualityId)
            val usedFallback = result.optBoolean("usedFallback")
            val fallback = if (usedFallback) " (fallback source)" else ""
            MornyeDownloadStateRepository.update(request.itemId) {
                it.copy(
                    status = MornyeDownloadStatus.COMPLETED,
                    progress = 100,
                    message = "Saved to Music/Sonora",
                    providerName = source,
                    qualityLabel = quality,
                    usedFallback = usedFallback,
                )
            }
            updateNotification("Saved via $source · $quality$fallback")
        } catch (cancelled: CancellationException) {
            val wasUserCancellation = cancelRequestedItems.remove(request.itemId) ||
                MornyeDownloadStateRepository.downloads.value
                    .firstOrNull { it.id == request.itemId }?.status == MornyeDownloadStatus.CANCEL_REQUESTED
            MornyeDownloadStateRepository.update(request.itemId) {
                if (wasUserCancellation) it.copy(status = MornyeDownloadStatus.CANCELLED, message = "Download cancelled")
                else it.copy(status = MornyeDownloadStatus.QUEUED, progress = 0, message = "Interrupted; waiting to resume")
            }
            // User cancellation ends this item; service/process cancellation leaves
            // the persisted request queued so a sticky restart can retry it.
            if (!wasUserCancellation) throw cancelled
        } catch (error: Exception) {
            val wasCancelling = MornyeDownloadStateRepository.downloads.value
                .firstOrNull { it.id == request.itemId }?.status == MornyeDownloadStatus.CANCEL_REQUESTED
            val verificationOpened = !wasCancelling && owner != null &&
                openPendingVerification(request, owner!!)
            if (verificationOpened) {
                MornyeDownloadStateRepository.update(request.itemId) {
                    it.copy(
                        status = MornyeDownloadStatus.QUEUED,
                        progress = 0,
                        message = "Waiting for extension verification in browser",
                    )
                }
                updateNotification("Verification required · return to Sonora to resume")
                throw CancellationException("Waiting for Mornye extension verification")
            }
            MornyeDownloadStateRepository.update(request.itemId) {
                it.copy(
                    status = if (wasCancelling) MornyeDownloadStatus.CANCELLED else MornyeDownloadStatus.FAILED,
                    message = if (wasCancelling) "Download cancelled" else (error.message?.take(600) ?: "Download failed"),
                )
            }
            updateNotification(error.message?.take(120) ?: "Download failed")
        } finally {
            if (runtime === owner) runtime = null
            withContext(Dispatchers.IO) { runCatching { owner?.close() } }
            val terminal = MornyeDownloadStateRepository.downloads.value
                .firstOrNull { it.id == request.itemId }?.status in setOf(
                    MornyeDownloadStatus.COMPLETED,
                    MornyeDownloadStatus.FAILED,
                    MornyeDownloadStatus.CANCELLED,
                )
            if (terminal) MornyeDownloadQueueStore.remove(this@MornyeDownloadService, request.itemId)
            cancelRequestedItems.remove(request.itemId)
            cancelSentItems.remove(request.itemId)
            activeItemId = null
        }
    }

    /**
     * Mornye owns the provider-specific signed-session protocol. Query each
     * eligible extension for a pending challenge and only open its validated
     * HTTPS auth URL; never construct provider-specific verification URLs here.
     */
    private suspend fun openPendingVerification(
        request: DownloadRequest,
        owner: MornyeRuntimeOwner,
    ): Boolean {
        for (extensionId in request.priorityOrder) {
            val challenge = runCatching {
                val raw = owner.pendingExtensionAuthJson(extensionId)
                if (raw.isBlank()) return@runCatching null
                val json = JSONObject(raw)
                if (json.optBoolean("authenticated")) return@runCatching null
                val authUrl = json.optString("auth_url").takeIf(String::isNotBlank)
                    ?: return@runCatching null
                val uri = Uri.parse(authUrl)
                if (uri.scheme != "https" || uri.host.isNullOrBlank() ||
                    uri.userInfo != null || uri.port !in listOf(-1, 443) ||
                    uri.fragment != null || authUrl.length > 4096
                ) return@runCatching null
                authUrl
            }.getOrNull() ?: continue
            return runCatching {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(challenge)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            }.getOrDefault(false)
        }
        return false
    }

    private suspend fun publishToMediaStore(file: File, request: DownloadRequest) =
        withContext(Dispatchers.IO) {
            val ext = file.extension.lowercase().takeIf { it.matches(Regex("[a-z0-9]{1,8}")) } ?: "bin"
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            val name = MornyeStagedFileValidator.safeDisplayName(
                requestedName = request.fileName,
                title = request.title,
                extension = ext,
            )
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.TITLE, request.title)
                put(MediaStore.Audio.Media.ARTIST, request.artist)
                put(MediaStore.Audio.Media.ALBUM, request.album)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Sonora")
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri: Uri = contentResolver.insert(collection, values)
                ?: throw IOException("MediaStore could not create track")
            try {
                contentResolver.openOutputStream(uri, "w")?.use { output ->
                    FileInputStream(file).use { input -> input.copyTo(output) }
                } ?: throw IOException("Could not open MediaStore output")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val ready = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                    check(contentResolver.update(uri, ready, null, null) == 1) {
                        "Could not finalize downloaded track"
                    }
                }
            } catch (error: Exception) {
                contentResolver.delete(uri, null, null)
                throw error
            }
        }

    private fun startForegroundCompat(message: String) {
        val notification = buildNotification(message, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(message: String, ongoing: Boolean = true) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(message, ongoing))
    }

    private fun buildNotification(message: String, ongoing: Boolean): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Sonora downloads")
            .setContentText(message)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .build()

    private fun finish(message: String, startId: Int) {
        updateNotification(message, false)
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelfResult(startId)
    }

    override fun onDestroy() {
        downloadJob?.cancel()
        pendingRequests.clear()
        scope.cancel()
        runtime?.close()
        runtime = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private data class DownloadRequest(
        val itemId: String, val trackId: String, val qualityId: String,
        val providerId: String?, val priorityOrder: List<String>,
        val title: String, val artist: String, val album: String, val fileName: String?
    ) {
        fun toCommandRequest() = MornyeDownloadCommands.Request(
            trackId = trackId,
            qualityId = qualityId,
            priorityOrder = priorityOrder,
            requestId = itemId,
            title = title,
            artist = artist,
            album = album,
            providerId = providerId,
            fileName = fileName,
        )

        companion object {
            fun from(intent: Intent): DownloadRequest? {
                val track = intent.getStringExtra(EXTRA_TRACK_ID)?.takeIf(String::isNotBlank) ?: return null
                val quality = intent.getStringExtra(EXTRA_QUALITY_ID)?.takeIf(String::isNotBlank) ?: return null
                val itemId = intent.getStringExtra(EXTRA_ITEM_ID)?.takeIf(String::isNotBlank)
                    ?: UUID.randomUUID().toString()
                val priority = intent.getStringArrayListExtra(EXTRA_PRIORITY_ORDER).orEmpty()
                if (priority.isEmpty()) return null
                return DownloadRequest(
                    itemId, track, quality,
                    intent.getStringExtra(EXTRA_PROVIDER_ID), priority,
                    intent.getStringExtra(EXTRA_TITLE).orEmpty(),
                    intent.getStringExtra(EXTRA_ARTIST).orEmpty(),
                    intent.getStringExtra(EXTRA_ALBUM).orEmpty(),
                    intent.getStringExtra(EXTRA_FILE_NAME)
                )
            }
        }
    }

    companion object {
        const val ACTION_DOWNLOAD = "org.sonora.android.mornye.DOWNLOAD"
        const val ACTION_CANCEL = "org.sonora.android.mornye.CANCEL"
        const val ACTION_RESUME = "org.sonora.android.mornye.RESUME"
        const val EXTRA_ITEM_ID = "item_id"
        const val EXTRA_TRACK_ID = "track_id"
        const val EXTRA_QUALITY_ID = "quality_id"
        const val EXTRA_PROVIDER_ID = "provider_id"
        const val EXTRA_PRIORITY_ORDER = "priority_order"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_ALBUM = "album"
        const val EXTRA_FILE_NAME = "file_name"
        private const val CHANNEL_ID = "sonora_downloads"
        private const val NOTIFICATION_ID = 4207
        private const val PROGRESS_INTERVAL_MS = 1_000L
    }
}
