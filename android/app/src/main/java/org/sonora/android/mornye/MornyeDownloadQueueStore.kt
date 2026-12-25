package org.sonora.android.mornye

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Durable FIFO request store. A request is persisted before the foreground
 * service is started and removed only when the service takes ownership of it.
 */
internal object MornyeDownloadQueueStore {
    private const val PREFS = "mornye_downloads"
    private const val KEY_PENDING = "pending_requests"

    @Synchronized
    fun enqueue(context: Context, request: MornyeDownloadCommands.Request) {
        val current = load(context).toMutableList()
        if (current.none { it.requestId == request.requestId }) current.add(request)
        save(context, current)
    }

    @Synchronized
    fun load(context: Context): List<MornyeDownloadCommands.Request> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PENDING, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val priorityJson = item.optJSONArray("priorityOrder") ?: JSONArray()
                    val priority = buildList {
                        for (priorityIndex in 0 until priorityJson.length()) {
                            val providerId = priorityJson.optString(priorityIndex)
                            if (providerId.isNotBlank()) add(providerId)
                        }
                    }
                    val trackId = item.optString("trackId")
                    val qualityId = item.optString("qualityId")
                    val requestId = item.optString("requestId")
                    if (trackId.isBlank() || qualityId.isBlank() || requestId.isBlank() || priority.isEmpty()) continue
                    runCatching {
                        MornyeDownloadCommands.Request(
                            trackId = trackId,
                            qualityId = qualityId,
                            priorityOrder = priority,
                            requestId = requestId,
                            title = item.optString("title"),
                            artist = item.optString("artist"),
                            album = item.optString("album"),
                            providerId = item.optString("providerId").takeIf(String::isNotBlank),
                            fileName = item.optString("fileName").takeIf(String::isNotBlank),
                        )
                    }.getOrNull()?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun remove(context: Context, requestId: String) {
        save(context, load(context).filterNot { it.requestId == requestId })
    }

    @Synchronized
    fun replace(context: Context, requests: List<MornyeDownloadCommands.Request>) {
        save(context, requests)
    }

    private fun save(context: Context, requests: List<MornyeDownloadCommands.Request>) {
        val array = JSONArray()
        requests.forEach { request ->
            val priority = JSONArray().apply { request.priorityOrder.forEach { put(it) } }
            array.put(
                JSONObject()
                    .put("requestId", request.requestId)
                    .put("trackId", request.trackId)
                    .put("qualityId", request.qualityId)
                    .put("priorityOrder", priority)
                    .put("title", request.title)
                    .put("artist", request.artist)
                    .put("album", request.album)
                    .put("providerId", request.providerId.orEmpty())
                    .put("fileName", request.fileName.orEmpty())
            )
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PENDING, array.toString()).commit()
    }
}
