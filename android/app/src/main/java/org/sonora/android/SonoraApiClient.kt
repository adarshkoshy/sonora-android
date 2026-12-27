package org.sonora.android

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SonoraAccount(val id: String, val email: String, val displayName: String?)
data class SonoraDevice(val id: String, val name: String, val platform: String, val createdAt: String, val lastSeenAt: String?)
data class SonoraAuthSession(val user: SonoraAccount, val accessToken: String, val expiresIn: Long)

/** Account API integration; local playback remains independent of this client. */
class SonoraApiClient(private val context: Context, private val baseUrl: String = BuildConfig.SONORA_API_BASE_URL) {
    private val tokenStore = SecureTokenStore(context)

    suspend fun register(email: String, password: String, displayName: String? = null) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("email", email).put("password", password)
        if (!displayName.isNullOrBlank()) body.put("displayName", displayName)
        authenticate("/auth/register", body)
    }

    suspend fun login(email: String, password: String) = withContext(Dispatchers.IO) {
        authenticate("/auth/login", JSONObject().put("email", email).put("password", password))
    }

    suspend fun currentAccount() = withContext(Dispatchers.IO) {
        request("GET", "/auth/me", authenticated = true).getJSONObject("user").toAccount()
    }

    suspend fun registerThisDevice() = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("sonora_device_identity", Context.MODE_PRIVATE)
        if (prefs.getString("device_id", null) == null) prefs.edit().putString("device_id", UUID.randomUUID().toString()).apply()
        val name = listOf(Build.MANUFACTURER, Build.MODEL).filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "Android device" }
        request("POST", "/devices", JSONObject().put("name", name.take(120)).put("platform", "android"), true)
            .getJSONObject("device").toDevice()
    }

    suspend fun devices() = withContext(Dispatchers.IO) {
        val array = request("GET", "/devices", authenticated = true).getJSONArray("devices")
        (0 until array.length()).map { array.getJSONObject(it).toDevice() }
    }

    suspend fun revokeDevice(deviceId: String) = withContext(Dispatchers.IO) {
        request("DELETE", "/devices/${deviceId}", authenticated = true)
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        try { if (tokenStore.read() != null) request("POST", "/auth/logout", authenticated = true) }
        finally { tokenStore.clear() }
    }

    fun hasSession(): Boolean = tokenStore.read() != null

    private fun authenticate(path: String, body: JSONObject): SonoraAuthSession {
        val response = request("POST", path, body, false)
        val session = SonoraAuthSession(response.getJSONObject("user").toAccount(), response.getString("accessToken"), response.optLong("expiresIn"))
        tokenStore.write(session.accessToken)
        return session
    }

    private fun request(method: String, path: String, body: JSONObject? = null, authenticated: Boolean): JSONObject {
        val connection = (URL(baseUrl.trimEnd('/') + "/api/v1" + path).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            if (authenticated) {
                val token = tokenStore.read() ?: throw SonoraApiException(401, "Sign in is required")
                setRequestProperty("Authorization", "Bearer $token")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode == HttpURLConnection.HTTP_NO_CONTENT) return JSONObject()
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (connection.responseCode !in 200..299) {
                val message = runCatching { JSONObject(text).getJSONObject("error").optString("message") }.getOrNull()
                throw SonoraApiException(connection.responseCode, message?.takeIf { it.isNotBlank() } ?: "Sonora API request failed")
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally { connection.disconnect() }
    }

    private fun JSONObject.toAccount() = SonoraAccount(getString("id"), getString("email"), optString("displayName").ifBlank { null })
    private fun JSONObject.toDevice() = SonoraDevice(getString("id"), getString("name"), getString("platform"), getString("createdAt"), optString("lastSeenAt").ifBlank { null })
}

class SonoraApiException(val statusCode: Int, message: String) : Exception(message)
