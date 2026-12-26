package org.sonora.android

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.AtomicFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

internal const val RADIO_PLAY = "org.sonora.android.PLAY_STATION"

internal data class RadioStation(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val address: String = "",
    val website: String = "",
    val logo: String = ""
) {
    val mediaId get() = "radio:$id"
    val host get() = address.toHttpUrlOrNull()?.host.orEmpty()

    fun validated(): RadioStation {
        require(name.trim().length in 1..100) { "Enter a station name of up to 100 characters." }
        fun url(value: String, field: String): String {
            val raw = value.trim()
            val parsed = raw.toHttpUrlOrNull()
            require(raw.length <= 4096 && parsed != null && raw.startsWith("${parsed.scheme}://", true) &&
                parsed.username.isEmpty() && parsed.password.isEmpty() && raw.none { it.isWhitespace() }) {
                "Enter a valid HTTP or HTTPS $field without login details."
            }
            return parsed.toString()
        }
        val picture = if (logo.isBlank()) "" else url(logo, "logo URL")
        return copy(name = name.trim(), address = url(address, "stream URL"),
            website = if (website.isBlank()) "" else url(website, "website URL"), logo = picture)
    }

    fun asTrack() = AudioTrack(
        -1L - id.hashCode().toLong().and(0xffffffffL), name, host, "", Uri.EMPTY,
        logo.takeIf { it.startsWith("https://") }?.let(Uri::parse), 0L
    )

    fun mediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(address)
        .apply {
            if (Uri.parse(address).path.orEmpty().endsWith(".m3u8", true)) setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        .setMediaMetadata(MediaMetadata.Builder().setTitle(name).setDisplayTitle(name)
            .setArtist(host).setArtworkUri(asTrack().artworkUri)
            .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION).build())
        .build()
}

// Keep user-entered stream addresses out of backups and the general playback snapshot.
internal class RadioStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "radio-stations.json"))

    fun read(): List<RadioStation> = synchronized(lock) {
        if (!file.baseFile.exists()) return emptyList()
        val array = JSONArray(file.readFully().toString(Charsets.UTF_8))
        List(array.length()) { index ->
            val row = array.getJSONObject(index)
            RadioStation(row.getString("id"), row.getString("name"), row.getString("address"),
                row.optString("website"), row.optString("logo")).validated()
        }
    }

    fun update(station: RadioStation, remove: Boolean): List<RadioStation> = synchronized(lock) {
        val rows = read().toMutableList()
        val i = rows.indexOfFirst { it.id == station.id }
        if (remove) {
            if (i >= 0) rows.removeAt(i)
        } else {
            val value = station.validated()
            require(rows.none { it.id != value.id && it.address == value.address }) {
                "This stream is already saved."
            }
            if (i < 0) rows.add(value) else rows[i] = value
        }
        write(rows)
        rows
    }

    fun merge(playlist: StationImport): RadioState = synchronized(lock) {
        val existing = read()
        val known = existing.mapTo(hashSetOf()) { it.address }
        val additions = playlist.stations.filter { known.add(it.address) }
        val rows = existing + additions
        if (additions.isNotEmpty()) write(rows)
        val duplicates = playlist.stations.size - additions.size
        RadioState(rows, false, notice = buildString {
            append("Imported ${additions.size} " + if (additions.size == 1) "station." else "stations.")
            if (duplicates > 0) append(" Already saved or repeated: $duplicates.")
            if (playlist.invalid > 0) append(" Invalid entries: ${playlist.invalid}.")
        })
    }

    private fun write(rows: List<RadioStation>) {
        val data = JSONArray()
        rows.forEach {
            data.put(JSONObject().put("id", it.id).put("name", it.name)
                .put("address", it.address).put("website", it.website).put("logo", it.logo))
        }
        val output = file.startWrite()
        try {
            output.write(data.toString().toByteArray())
            file.finishWrite(output)
        } catch (e: IOException) {
            file.failWrite(output)
            throw e
        }
    }

    private companion object { val lock = Any() }
}

internal data class RadioState(
    val stations: List<RadioStation> = emptyList(),
    val busy: Boolean = true,
    val error: String? = null,
    val notice: String? = null
)

internal class RadioModel(app: Application) : AndroidViewModel(app) {
    private val store = RadioStore(app)
    private val mutable = MutableStateFlow(RadioState())
    val state = mutable.asStateFlow()
    init {
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) { runCatching { store.read() } }
            mutable.value = rows.fold({ RadioState(it, false) },
                { RadioState(busy = false, error = "Could not read saved stations.") })
        }
    }

    fun clearError() { mutable.value = state.value.copy(error = null, notice = null) }

    fun importPlaylist(uri: Uri, controller: MediaController?) = transfer(controller) {
        val resolver = getApplication<Application>().contentResolver
        val playlist = checkNotNull(resolver.openInputStream(uri)).use(RadioM3u::read)
        store.merge(playlist)
    }

    fun exportPlaylist(uri: Uri) = transfer {
        val rows = store.read()
        val resolver = getApplication<Application>().contentResolver
        checkNotNull(resolver.openOutputStream(uri, "wt")).use { RadioM3u.write(it, rows) }
        RadioState(rows, false, notice = "Exported ${rows.size} " +
            if (rows.size == 1) "station." else "stations.")
    }

    private fun transfer(controller: MediaController? = null, action: () -> RadioState) {
        if (state.value.busy) return
        mutable.value = state.value.copy(busy = true, error = null, notice = null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(action) }
            if (result.getOrNull()?.stations?.size != state.value.stations.size && result.isSuccess &&
                controller?.currentMediaItem?.mediaId?.startsWith("radio:") == true) {
                refreshQueue(controller)
            }
            mutable.value = result.getOrElse {
                state.value.copy(busy = false, error = if (it is IllegalArgumentException) it.message
                    else "Could not access the playlist. Try another file or location.")
            }
        }
    }

    private fun refreshQueue(controller: MediaController) {
        controller.sendCustomCommand(SessionCommand(RADIO_PLAY, Bundle.EMPTY),
            Bundle().apply { putBoolean("refresh", true) })
    }

    fun play(controller: MediaController?, id: String) {
        clearError()
        viewModelScope.launch {
            val result = controller?.sendCustomCommand(SessionCommand(RADIO_PLAY, Bundle.EMPTY),
                Bundle().apply { putString("id", id) })?.await()
            if (result?.resultCode != SessionResult.RESULT_SUCCESS) {
                mutable.value = state.value.copy(error = "Player unavailable. Try again.")
            }
        }
    }

    fun save(station: RadioStation, remove: Boolean, controller: MediaController?, done: () -> Unit) {
        if (state.value.busy) return
        mutable.value = state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { store.update(station, remove) } }
            val rows = result.getOrElse {
                mutable.value = state.value.copy(busy = false, error =
                    if (it is IllegalArgumentException) it.message else "Could not save stations.")
                return@launch
            }
            mutable.value = RadioState(rows, false)
            if (controller != null && controller.currentMediaItem?.mediaId?.startsWith("radio:") == true) {
                val current = controller.currentMediaItem?.mediaId
                if (remove && current == station.mediaId) {
                    controller.stop()
                    controller.clearMediaItems()
                } else {
                    // The service refreshes the station list without starting a paused player.
                    refreshQueue(controller)
                }
            }
            done()
        }
    }
}
