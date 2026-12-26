package org.sonora.android.mornye

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

data class MornyeProviderCatalogState(
    val loading: Boolean = false,
    val installing: Boolean = false,
    val providers: List<MornyeDownloadProvider> = emptyList(),
    val error: String? = null,
    val message: String? = null,
)

class MornyeProviderCatalogViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(MornyeProviderCatalogState())
    val state: StateFlow<MornyeProviderCatalogState> = mutableState.asStateFlow()

    fun refresh(context: Context, message: String? = null) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(loading = true, error = null, message = message)
            var owner: MornyeRuntimeOwner? = null
            try {
                val version = appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName ?: "0"
                val activeOwner = MornyeRuntimeOwner.create(appContext, version)
                owner = activeOwner
                val json = activeOwner.downloadProvidersJson(emptyList())
                val providers = MornyeProviderCatalogParser.parse(json)
                mutableState.value = mutableState.value.copy(
                    loading = false,
                    providers = providers,
                    error = null,
                )
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    loading = false,
                    error = error.message ?: "Could not load Mornye providers",
                )
            } finally {
                withContext(Dispatchers.IO) { runCatching { owner?.close() } }
            }
        }
    }

    fun installPackage(context: Context, uri: Uri, expectedHash: String = "") {
        if (state.value.installing) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(installing = true, error = null, message = null)
            var owner: MornyeRuntimeOwner? = null
            var stagedPackage: File? = null
            try {
                val packageFile = withContext(Dispatchers.IO) {
                    val directory = File(appContext.cacheDir, "mornye/import")
                    if (!directory.exists() && !directory.mkdirs()) {
                        throw IOException("Could not create extension import directory")
                    }
                    val destination = File(directory, "extension-${UUID.randomUUID()}.mornye-ext")
                    stagedPackage = destination
                    val input = if (uri.scheme == "https") {
                        val response = org.sonora.android.repoHttp.newCall(
                            okhttp3.Request.Builder().url(uri.toString()).build()
                        ).execute()
                        if (!response.isSuccessful) {
                            response.close()
                            throw IOException("Extension download failed")
                        }
                        response.body.byteStream()
                    } else appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("Could not open selected extension package")
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    java.security.DigestInputStream(input, digest).use { source ->
                        FileOutputStream(destination).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var total = 0L
                            while (true) {
                                val count = source.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > MAX_PACKAGE_BYTES) {
                                    throw IOException("Extension package exceeds the 100 MB import limit")
                                }
                                output.write(buffer, 0, count)
                            }
                            output.fd.sync()
                        }
                    }
                    if (expectedHash.isNotBlank() && digest.digest().joinToString("") { "%02x".format(it) } != expectedHash) {
                        throw IOException("Extension checksum mismatch")
                    }
                    if (destination.length() == 0L) throw IOException("Selected extension package is empty")
                    destination
                }
                val version = appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName ?: "0"
                val activeOwner = MornyeRuntimeOwner.create(appContext, version)
                owner = activeOwner
                val info = org.json.JSONObject(activeOwner.installPackage(packageFile.absolutePath))
                val installedId = info.getString("id")
                withContext(Dispatchers.IO) { activeOwner.close() }
                owner = null
                mutableState.value = mutableState.value.copy(installing = false)
                refresh(appContext, if (info.optBoolean("enabled")) "Installed $installedId"
                    else "Installed $installedId, but it is disabled.")
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    installing = false,
                    error = error.message ?: "Extension installation failed",
                )
            } finally {
                withContext(Dispatchers.IO) {
                    runCatching { owner?.close() }
                    stagedPackage?.delete()
                }
            }
        }
    }

    companion object {
        private const val MAX_PACKAGE_BYTES = 100L * 1024L * 1024L
    }
}
