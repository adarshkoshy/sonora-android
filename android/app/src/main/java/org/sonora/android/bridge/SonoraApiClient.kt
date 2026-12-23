package org.sonora.android.bridge

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.isActive

data class ProviderQualityOption(
    val id: String,
    val label: String,
    val kind: String,
    val description: String?
)

data class ProviderDescriptor(
    val id: String,
    val name: String,
    val priority: Int,
    val qualityOptions: List<ProviderQualityOption>
)

data class DownloadSelection(
    val providerId: String,
    val providerName: String,
    val qualityId: String,
    val qualityLabel: String,
    val qualityKind: String,
    val usedFallback: Boolean,
    val fallbackReason: String?
)

/**
 * HTTPS-only Android client for the Sonora Node API.
 *
 * The API token is supplied by the caller and is never persisted or logged here.
 * Playback, MediaSession, extension execution, and download I/O remain native responsibilities.
 */
class SonoraApiClient(
    baseUrl: String,
    private val bearerToken: String? = null,
    private val httpClient: OkHttpClient = OkHttpClient()
) {
    private val base: HttpUrl = validateEndpoint(baseUrl, bearerToken)

    suspend fun getProviders(): List<ProviderDescriptor> {
        val payload = execute(
            Request.Builder()
                .url(base.newBuilder().addPathSegments("v1/providers").build())
                .get()
                .build()
        )
        val providers = payload.optJSONArray("providers") ?: JSONArray()
        return buildList(providers.length()) {
            for (index in 0 until providers.length()) {
                add(providers.getJSONObject(index).toProviderDescriptor())
            }
        }
    }

    suspend fun resolveDownload(providerId: String?, qualityId: String): DownloadSelection {
        require(qualityId.isNotBlank()) { "qualityId must not be blank" }
        val preference = JSONObject().put("qualityId", qualityId)
        if (!providerId.isNullOrBlank()) preference.put("providerId", providerId)
        val body = JSONObject().put("preference", preference).toString()
            .toRequestBody(JSON_MEDIA_TYPE)
        val payload = execute(
            Request.Builder()
                .url(base.newBuilder().addPathSegments("v1/download/resolve").build())
                .post(body)
                .build()
        )
        return payload.getJSONObject("selection").toDownloadSelection()
    }

    private suspend fun execute(request: Request): JSONObject =
        suspendCancellableCoroutine { continuation ->
            val authenticated = request.newBuilder()
                .header("Accept", "application/json")
                .apply { bearerToken?.let { header("Authorization", "Bearer $it") } }
                .build()
            val call = httpClient.newCall(authenticated)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, error: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val text = it.body?.string().orEmpty()
                        if (!it.isSuccessful) {
                            val message = runCatching { JSONObject(text).optString("error") }
                                .getOrNull().orEmpty()
                            val error = message.ifBlank { "Sonora API request failed (${it.code})" }
                            if (continuation.isActive) continuation.resumeWithException(IOException(error))
                            return
                        }
                        try {
                            val json = JSONObject(text)
                            if (continuation.isActive) continuation.resume(json)
                        } catch (error: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(
                                IOException("Sonora API returned invalid JSON", error)
                            )
                        }
                    }
                }
            })
        }

    private fun JSONObject.toProviderDescriptor(): ProviderDescriptor {
        val options = optJSONArray("qualityOptions") ?: JSONArray()
        return ProviderDescriptor(
            id = getString("id"),
            name = getString("name"),
            priority = optInt("priority", 0),
            qualityOptions = buildList(options.length()) {
                for (index in 0 until options.length()) {
                    val option = options.getJSONObject(index)
                    add(
                        ProviderQualityOption(
                            id = option.getString("id"),
                            label = option.getString("label"),
                            kind = option.getString("kind"),
                            description = option.optString("description").takeIf(String::isNotBlank)
                        )
                    )
                }
            }
        )
    }

    private fun JSONObject.toDownloadSelection() = DownloadSelection(
        providerId = getString("providerId"),
        providerName = getString("providerName"),
        qualityId = getString("qualityId"),
        qualityLabel = getString("qualityLabel"),
        qualityKind = getString("qualityKind"),
        usedFallback = getBoolean("usedFallback"),
        fallbackReason = optString("fallbackReason").takeIf(String::isNotBlank)
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        internal fun validateEndpoint(baseUrl: String, bearerToken: String?): HttpUrl {
            val endpoint = baseUrl.trimEnd('/').toHttpUrlOrNull()
                ?: throw IllegalArgumentException("Sonora API base URL is invalid")
            require(endpoint.encodedUsername.isEmpty() && endpoint.encodedPassword.isEmpty()) {
                "API base URL must not contain embedded credentials"
            }
            require(endpoint.query == null && endpoint.fragment == null) {
                "API base URL must not contain query parameters or a fragment"
            }
            require(endpoint.encodedPath == "/") {
                "API base URL must be an origin without a path"
            }
            require(endpoint.scheme == "https") {
                "Android connections to the Sonora API require HTTPS"
            }
            require(!bearerToken.isNullOrBlank() && bearerToken.length >= 32) {
                "A bearer token of at least 32 characters is required"
            }
            return endpoint
        }
    }
}
