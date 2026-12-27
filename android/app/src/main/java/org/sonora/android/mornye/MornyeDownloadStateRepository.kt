package org.sonora.android.mornye

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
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

/** Process-independent download history and observable UI state. */
object MornyeDownloadStateRepository {
    private const val PREFS = "mornye_downloads"
    private const val KEY_STATES = "download_states"
    private val mutableDownloads = MutableStateFlow<List<MornyeDownloadState>>(emptyList())
    val downloads: StateFlow<List<MornyeDownloadState>> = mutableDownloads.asStateFlow()
    @Volatile private var initialized = false
    private var appContext: Context? = null

    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        val raw = appContext!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STATES, null)
        mutableDownloads.value = recoverInterrupted(decode(raw))
        initialized = true
        persist()
    }

    @Synchronized
    fun enqueue(state: MornyeDownloadState) {
        mutableDownloads.value = mutableDownloads.value.filterNot { it.id == state.id } + state
        persist()
    }

    @Synchronized
    fun update(id: String, transform: (MornyeDownloadState) -> MornyeDownloadState) {
        mutableDownloads.value = mutableDownloads.value.map { if (it.id == id) transform(it) else it }
        persist()
    }

    @Synchronized
    fun removeTerminal(keepMostRecent: Int = 50) {
        val active = mutableDownloads.value.filter { it.status !in TERMINAL_STATUSES }
        val terminal = mutableDownloads.value.filter { it.status in TERMINAL_STATUSES }.takeLast(keepMostRecent)
        mutableDownloads.value = active + terminal
        persist()
    }

    @Synchronized
    private fun persist() {
        val context = appContext ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_STATES, encode(mutableDownloads.value)).commit()
    }

    internal fun encode(states: List<MornyeDownloadState>): String {
        val array = JSONArray()
        states.forEach { state ->
            array.put(
                JSONObject()
                    .put("id", state.id)
                    .put("trackId", state.trackId)
                    .put("title", state.title)
                    .put("status", state.status.name)
                    .put("progress", state.progress.coerceIn(0, 100))
                    .put("message", state.message)
                    .put("providerName", state.providerName.orEmpty())
                    .put("qualityLabel", state.qualityLabel.orEmpty())
                    .put("usedFallback", state.usedFallback)
            )
        }
        return array.toString()
    }

    internal fun recoverInterrupted(states: List<MornyeDownloadState>): List<MornyeDownloadState> =
        states.map { state ->
            if (state.status in ACTIVE_STATUSES) state.copy(
                status = MornyeDownloadStatus.QUEUED,
                progress = 0,
                message = "Waiting to resume after app restart",
            ) else state
        }

    internal fun decode(raw: String?): List<MornyeDownloadState> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val status = runCatching {
                        MornyeDownloadStatus.valueOf(item.optString("status"))
                    }.getOrNull() ?: continue
                    val id = item.optString("id")
                    val trackId = item.optString("trackId")
                    if (id.isBlank() || trackId.isBlank()) continue
                    add(
                        MornyeDownloadState(
                            id = id,
                            trackId = trackId,
                            title = item.optString("title"),
                            status = status,
                            progress = item.optInt("progress").coerceIn(0, 100),
                            message = item.optString("message"),
                            providerName = item.optString("providerName").takeIf(String::isNotBlank),
                            qualityLabel = item.optString("qualityLabel").takeIf(String::isNotBlank),
                            usedFallback = item.optBoolean("usedFallback"),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private val ACTIVE_STATUSES = setOf(
        MornyeDownloadStatus.PREPARING,
        MornyeDownloadStatus.DOWNLOADING,
        MornyeDownloadStatus.SAVING,
        MornyeDownloadStatus.CANCEL_REQUESTED,
    )
    private val TERMINAL_STATUSES = setOf(
        MornyeDownloadStatus.COMPLETED,
        MornyeDownloadStatus.FAILED,
        MornyeDownloadStatus.CANCELLED,
    )
}
