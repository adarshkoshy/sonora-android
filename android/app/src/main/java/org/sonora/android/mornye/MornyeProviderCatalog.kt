package org.sonora.android.mornye

import org.json.JSONArray
import org.json.JSONObject

data class MornyeQualityChoice(
    val id: String,
    val label: String,
    val kind: String,
    val description: String,
)

data class MornyeDownloadProvider(
    val id: String,
    val name: String,
    val priority: Int,
    val qualityOptions: List<MornyeQualityChoice>,
)

object MornyeProviderCatalogParser {
    fun parse(json: String): List<MornyeDownloadProvider> {
        val array = JSONArray(json)
        return buildList {
            for (index in 0 until array.length()) {
                val provider = array.optJSONObject(index) ?: continue
                val id = provider.optString("providerId").trim()
                if (id.isEmpty()) continue
                val options = provider.optJSONArray("qualityOptions") ?: JSONArray()
                val qualities = buildList {
                    for (qualityIndex in 0 until options.length()) {
                        val option = options.optJSONObject(qualityIndex) ?: continue
                        val qualityId = option.optString("id").trim()
                        val label = option.optString("label").trim()
                        if (qualityId.isEmpty() || label.isEmpty()) continue
                        add(
                            MornyeQualityChoice(
                                id = qualityId,
                                label = label,
                                kind = option.optString("kind").trim(),
                                description = option.optString("description").trim(),
                            )
                        )
                    }
                }
                add(
                    MornyeDownloadProvider(
                        id = id,
                        name = provider.optString("providerName", id).ifBlank { id },
                        priority = provider.optInt("priority", Int.MAX_VALUE),
                        qualityOptions = qualities,
                    )
                )
            }
        }.sortedBy { it.priority }
    }
}
