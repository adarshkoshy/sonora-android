package org.sonora.android.mornye

import org.json.JSONArray
import org.json.JSONObject

/**
 * One item reported by Mornye's native progress registry.
 *
 * [progress] is normalized to 0.0..1.0. Byte counts and transfer speed remain
 * source-reported values; an unknown total is represented as zero.
 */
data class MornyeDownloadProgress(
    val itemId: String,
    val bytesTotal: Long,
    val bytesReceived: Long,
    val progress: Double,
    val speedMbps: Double,
    val isDownloading: Boolean,
    val status: String,
    val stage: String,
)

data class MornyeProgressUpdate(
    val sequence: Long,
    val reset: Boolean,
    val items: Map<String, MornyeDownloadProgress>,
    val removed: Set<String>,
)

object MornyeProgressJson {
    fun parseSnapshot(json: String): Map<String, MornyeDownloadProgress> {
        val root = JSONObject(json)
        return parseItems(root.optJSONObject("items") ?: JSONObject())
    }

    fun parseDelta(json: String): MornyeProgressUpdate {
        val root = JSONObject(json)
        val sequence = root.optLong("seq", -1L)
        require(sequence >= 0L) { "Mornye progress delta has no valid sequence" }
        val removedArray = root.optJSONArray("removed") ?: JSONArray()
        val removed = buildSet {
            for (index in 0 until removedArray.length()) {
                removedArray.optString(index).takeIf(String::isNotBlank)?.let(::add)
            }
        }
        return MornyeProgressUpdate(
            sequence = sequence,
            reset = root.optBoolean("reset", false),
            items = parseItems(root.optJSONObject("items") ?: JSONObject()),
            removed = removed,
        )
    }

    private fun parseItems(items: JSONObject): Map<String, MornyeDownloadProgress> {
        val result = linkedMapOf<String, MornyeDownloadProgress>()
        val keys = items.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val item = items.optJSONObject(key) ?: continue
            val rawProgress = item.optDouble("progress", 0.0)
            val rawSpeed = item.optDouble("speed_mbps", 0.0)
            result[key] = MornyeDownloadProgress(
                itemId = item.optString("item_id", key).ifBlank { key },
                bytesTotal = item.optLong("bytes_total", 0L).coerceAtLeast(0L),
                bytesReceived = item.optLong("bytes_received", 0L).coerceAtLeast(0L),
                progress = rawProgress.takeIf(Double::isFinite)?.coerceIn(0.0, 1.0) ?: 0.0,
                speedMbps = rawSpeed.takeIf(Double::isFinite)?.coerceAtLeast(0.0) ?: 0.0,
                isDownloading = item.optBoolean("is_downloading", false),
                status = item.optString("status", "unknown"),
                stage = item.optString("stage", ""),
            )
        }
        return result
    }
}
