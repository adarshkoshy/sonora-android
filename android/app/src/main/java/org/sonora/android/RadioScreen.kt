package org.sonora.android

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import dev.chrisbanes.haze.HazeState

@Composable
internal fun RadioScreen(
    model: RadioModel,
    state: RadioState,
    controller: MediaController?,
    hasPlayer: Boolean,
    haze: HazeState,
    play: (RadioStation) -> Unit
) {
    val context = LocalContext.current
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importPlaylist(uri, controller)
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) model.exportPlaylist(uri)
    }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<RadioStation?>(null) }
    var current by remember(controller) { mutableStateOf(controller?.currentMediaItem?.mediaId) }
    var playing by remember(controller) { mutableStateOf(controller?.isPlaying == true) }
    var failed by remember(controller) { mutableStateOf(controller?.playerError != null) }
    var tuning by remember(controller) { mutableStateOf(false) }
    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                current = player.currentMediaItem?.mediaId
                playing = player.isPlaying
                tuning = player.playbackState == Player.STATE_BUFFERING
                failed = player.playerError != null
            }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }
    fun edit(id: String) {
        model.clearError()
        editing = id
    }
    val accent = MaterialTheme.colorScheme.primary
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = if (hasPlayer)
            SonoraSpacing.GlassChromeClearanceWithPlayer else SonoraSpacing.GlassChromeClearance),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SonoraPageHeader("Internet radio", "Radio") {
                if (state.stations.isNotEmpty()) FilledTonalButton(onClick = { edit("") }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add station")
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    modifier = Modifier.weight(1f), enabled = !state.busy,
                    onClick = { importFile.launch(arrayOf("*/*")) }
                ) {
                    Icon(Icons.Rounded.FileOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import M3U")
                }
                OutlinedButton(
                    modifier = Modifier.weight(1f), enabled = !state.busy && state.stations.isNotEmpty(),
                    onClick = { exportFile.launch("Sonora Radio.m3u") }
                ) {
                    Icon(Icons.Rounded.SaveAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export M3U")
                }
            }
            if (state.busy && state.stations.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.notice?.let { Text(it, Modifier.padding(vertical = 8.dp), color = accent) }
        }
        if (state.error != null && editing == null && deleting == null) item {
            Text(state.error, color = MaterialTheme.colorScheme.error)
        }
        if (state.busy && state.stations.isEmpty()) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        else if (state.stations.isEmpty()) item {
            Column(Modifier.fillMaxWidth().sonoraInsetPanel().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Radio, null, Modifier.size(44.dp), tint = accent)
                Text("Save your first station", style = MaterialTheme.typography.titleLarge)
                Text("Paste a station’s audio stream URL to listen here. You can also use a PLS or M3U playlist.",
                    color = SonoraColors.Ink.copy(alpha = .78f))
                Button(onClick = { edit("") }) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add station")
                }
            }
        } else {
            item {
                Text("Saved stations · ${state.stations.size}", color = accent,
                    style = MaterialTheme.typography.titleMedium)
            }
            items(state.stations, key = { it.id }) { station ->
                val active = current == station.mediaId
                val paused = active && !playing && !failed && !tuning
                var menu by remember { mutableStateOf(false) }
                Column(Modifier.fillMaxWidth().sonoraInsetPanel()) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clickable(onClickLabel =
                            if (active && playing) "Pause station" else "Play station") {
                            when {
                                active && playing -> controller?.pause()
                                paused && controller?.playbackState == Player.STATE_READY -> controller.play()
                                else -> play(station)
                            }
                        }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (station.logo.startsWith("https://")) {
                                SonoraArtwork(station.logo, null, Modifier.size(46.dp), SonoraCorners.Standard)
                            } else Icon(Icons.Rounded.Radio, null, Modifier.size(40.dp), tint = accent)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(station.name, fontWeight = FontWeight.SemiBold, maxLines = 2,
                                    color = if (active) accent else SonoraColors.Ink, overflow = TextOverflow.Ellipsis)
                                Text(when {
                                    active && failed -> "Couldn’t connect. Tap to retry."
                                    active && tuning -> "Connecting…"
                                    active && playing -> "Live · ${station.host}"
                                    paused -> "Paused · ${station.host}"
                                    else -> station.host
                                }, style = MaterialTheme.typography.bodySmall,
                                    color = if (active && failed) MaterialTheme.colorScheme.error else SonoraColors.Ink.copy(alpha = .74f),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(if (active && playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                null, tint = accent)
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Rounded.MoreVert, "Options for ${station.name}")
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Edit station") }, onClick = {
                                    menu = false
                                    edit(station.id)
                                })
                                DropdownMenuItem(text = { Text("Copy stream address") }, onClick = {
                                    menu = false
                                    context.getSystemService(ClipboardManager::class.java)
                                        .setPrimaryClip(ClipData.newPlainText(station.name, station.address))
                                })
                                if (station.website.isNotEmpty()) DropdownMenuItem(text = { Text("Open website") }, onClick = {
                                    menu = false
                                    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(station.website))) }
                                    catch (_: android.content.ActivityNotFoundException) {
                                        Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
                                    }
                                })
                                DropdownMenuItem(text = { Text("Remove station") }, onClick = {
                                    menu = false
                                    model.clearError()
                                    deleting = station
                                })
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { key ->
        val original = remember(key) { state.stations.firstOrNull { it.id == key } ?: RadioStation() }
        var name by rememberSaveable(key) { mutableStateOf(original.name) }
        var url by rememberSaveable(key) { mutableStateOf(original.address) }
        var website by rememberSaveable(key) { mutableStateOf(original.website) }
        var logo by rememberSaveable(key) { mutableStateOf(original.logo) }
        fun close() { editing = null; model.clearError() }
        AlertDialog(
            onDismissRequest = { if (!state.busy) close() },
            shape = RoundedCornerShape(SonoraCorners.Large),
            containerColor = Color.Transparent,
            modifier = Modifier.sonoraGlassSurface(haze, SonoraGlassTokens.glassBlurDialog, SonoraGlassTokens.sonoraGlassFillStrong),
            title = { Text(if (key.isEmpty()) "Add radio station" else "Edit radio station") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    OutlinedTextField(name, { name = it; model.clearError() }, label = { Text("Station name") }, singleLine = true)
                    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    OutlinedTextField(url, { url = it; model.clearError() }, label = { Text("Stream URL") },
                        placeholder = { Text("https://example.org/live") }, keyboardOptions = keyboard, singleLine = true)
                    if (url.trim().startsWith("http://", true)) Text("HTTP streams are unencrypted. Use HTTPS when available.",
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(website, { website = it; model.clearError() }, label = { Text("Website (optional)") },
                        keyboardOptions = keyboard, singleLine = true)
                    OutlinedTextField(logo, { logo = it; model.clearError() }, label = { Text("Logo URL (optional)") },
                        keyboardOptions = keyboard, singleLine = true)
                }
            },
            confirmButton = {
                Button(enabled = !state.busy, onClick = {
                    model.save(original.copy(name = name, address = url, website = website, logo = logo),
                        false, controller) { close() }
                }) { Text("Save station") }
            },
            dismissButton = { TextButton(enabled = !state.busy, onClick = ::close) { Text("Cancel") } }
        )
    }
    deleting?.let { station ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Remove station?") },
            text = { Text(state.error ?: "Remove ${station.name} from your saved stations?") },
            confirmButton = {
                TextButton(enabled = !state.busy, onClick = {
                    model.save(station, true, controller) { deleting = null }
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun StationArt(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Box(modifier.sonoraInsetPanel(SonoraCorners.Standard), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val unit = size.minDimension
            drawCircle(color.copy(alpha = .12f), unit * .31f)
            for (step in 1..6) {
                drawCircle(color.copy(alpha = .22f - step * .03f), unit * (.23f + .09f * step),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = unit * .006f))
            }
        }
        Icon(Icons.Rounded.Radio, null, Modifier.fillMaxSize(.43f), tint = color)
    }
}
