package org.sonora.android

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun PlaylistFiles(name: String, tracks: List<AudioTrack>, refresh: () -> Unit) {
    val context = LocalContext.current
    val files = remember { M3uPlaylistFileRepository(context) }
    val resolver = remember { M3uMediaStoreResolver(context) }
    val store = remember { PlaylistStore(context) }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun transfer(action: suspend () -> String) {
        busy = true
        scope.launch {
            try {
                message = action()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Could not access this playlist. Check your file permissions."
            } finally {
                busy = false
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) transfer {
            val entries = files.import(uri) ?: return@transfer "Could not read the M3U file."
            val match = resolver.resolve(entries)
            val count = store.merge(name, match.matchedTrackIds)
            refresh()
            "Added $count · Unmatched ${match.unmatchedLocations.size} · Ambiguous ${match.ambiguousLocations.size}"
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) transfer {
            val entries = resolver.exportEntries(store.trackIds(name), tracks)
            if (entries.isNotEmpty() && files.export(uri, entries)) "Exported ${entries.size} songs."
            else "Could not export this playlist."
        }
    }
    Row {
        TextButton({ importer.launch(arrayOf("*/*")) }, enabled = !busy) { Text("Import M3U") }
        TextButton({ exporter.launch("$name.m3u") }, enabled = !busy && store.trackIds(name).isNotEmpty()) {
            Text("Export M3U")
        }
    }
    if (busy) LinearProgressIndicator()
    if (message.isNotBlank()) Text(message)
}

@Composable
internal fun LocalLyricsButton(id: Long, position: Long) {
    val context = LocalContext.current
    val repo = remember { LocalLyricsRepository(context) }
    var visible by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        val uri = data.data ?: return@rememberLauncherForActivityResult
        message = if (repo.associate(id, uri, data.flags)) "" else "Could not retain access to this document."
        revision++
    }
    IconButton({ visible = true }) { Icon(Icons.Rounded.Lyrics, "Synced lyrics", tint = Color.White) }
    if (!visible) return
    val lines by produceState<List<TimedLyricLine>>(emptyList(), id, revision) { value = repo.load(id).orEmpty() }
    val current = lines.binarySearchBy(position) { it.timeMs }.let { if (it < 0) -it - 2 else it }
    val scroll = rememberLazyListState()
    LaunchedEffect(current, lines) { if (current >= 0) scroll.scrollToItem((current - 1).coerceAtLeast(0)) }
    AlertDialog(onDismissRequest = { visible = false }, title = { Text("Synced lyrics") }, text = {
        Column {
            if (message.isNotEmpty()) Text(message)
            if (lines.isEmpty()) Text("Choose a timed .lrc file for this song.")
            LazyColumn(Modifier.heightIn(max = 320.dp), state = scroll) {
                itemsIndexed(lines) { index, line ->
                    Text(line.text, Modifier.padding(vertical = 6.dp),
                        color = if (current == index) MaterialTheme.colorScheme.primary else LocalContentColor.current.copy(.65f))
                }
            }
        }
    }, confirmButton = {
        TextButton({ picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }) }) { Text("Choose .lrc") }
    }, dismissButton = { TextButton({ visible = false }) { Text("Close") } })
}
