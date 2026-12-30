package org.sonora.android

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.sonora.android.echo.EchoPackage
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController

@Composable
internal fun EchoScreen(
    model: EchoBrowserModel,
    state: EchoState,
    local: MediaController?,
    hasPlayer: Boolean,
    onSwitch: () -> Unit,
    onExit: () -> Unit
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) model.install(uri = it)
    }
    val folder = state.path.lastOrNull()
    fun back() {
        if (state.path.size > 1) model.browse(state.path.dropLast(1)) else onExit()
    }
    BackHandler { back() }
    LaunchedEffect(Unit) {
        // Each entry from Settings opens the Echo catalog root, not the last nested folder.
        if (!state.installing) model.browse(emptyList())
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::back) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back from Echo")
            }
            Text(folder?.title ?: "Echo extensions", Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = { model.browse() }, enabled = !state.loading) {
                Icon(Icons.Rounded.Refresh, "Refresh Echo")
            }
            EchoSwitch(onSwitch)
        }
        if (folder?.search == true) {
            var query by remember(folder) { mutableStateOf(folder.query) }
            val focus = LocalFocusManager.current
            fun search() {
                focus.clearFocus()
                model.browse(state.path.dropLast(1) + folder.copy(query = query.trim()))
            }
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 12.dp),
                singleLine = true, label = { Text("Search this extension") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                trailingIcon = {
                    IconButton(onClick = ::search) { Icon(Icons.Rounded.Search, "Run search") }
                }
            )
        }
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        key(state.path) {
            LazyColumn(
                contentPadding = PaddingValues(top = 12.dp, bottom = if (hasPlayer)
                    SonoraSpacing.GlassChromeClearanceWithPlayer else SonoraSpacing.GlassChromeClearance),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.path.size <= 1) item {
                    Column(Modifier.fillMaxWidth().sonoraInsetPanel().padding(16.dp)) {
                        Text("Music from Echo", style = MaterialTheme.typography.titleMedium)
                        Text("Install the pinned radio providers here, or add a verified music extension from the Extension Repo. Catalog packages are checked against their SHA-256 digest and Echo APK manifest before loading. Extensions run with Sonora's permissions.",
                            color = SonoraColors.Ink.copy(alpha = .8f), style = MaterialTheme.typography.bodyMedium)
                        EchoPackage.entries.forEach { pkg ->
                            val installed = state.items.any { it.mediaId == "root/${pkg.id}" }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(pkg.label, fontWeight = FontWeight.SemiBold)
                                    Text("v${pkg.revision}", style = MaterialTheme.typography.bodySmall)
                                }
                                OutlinedButton(
                                    enabled = !state.loading && !state.installing,
                                    onClick = { if (installed) model.remove(pkg) else model.install(pkg) }
                                ) { Text(if (installed) "Remove" else "Install") }
                            }
                        }
                        TextButton(enabled = !state.loading && !state.installing,
                            onClick = { picker.launch(arrayOf("*/*")) }) { Text("Import .eapk file") }
                        if (state.installing) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
                if (state.error != null) item {
                    Text(state.error)
                    OutlinedButton(onClick = { model.browse() }) { Text("Retry") }
                } else if (!state.loading && state.items.isEmpty() &&
                    !(folder?.search == true && folder.query.isBlank())) item {
                    Text(if (state.path.size <= 1) "Choose an extension above to start browsing."
                        else "No results in this section.")
                }
                items(state.items) { item ->
                    val meta = item.mediaMetadata
                    val playable = meta.isPlayable == true
                    val enabled = playable || meta.isBrowsable == true
                    val title = meta.title?.toString().orEmpty().ifBlank { "Untitled" }
                    Row(
                        Modifier.fillMaxWidth().sonoraInsetPanel().clickable(enabled = enabled) {
                            if (playable) model.play(item, local)
                            else model.browse(state.path + EchoFolder(item.mediaId, title))
                        }.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SonoraArtwork(meta.artworkUri?.takeIf { it.scheme == "https" }, null,
                            Modifier.size(44.dp), SonoraCorners.Standard)
                        Column(Modifier.weight(1f)) {
                            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val caption = if (!enabled) "Unavailable" else meta.artist ?: meta.subtitle
                            if (!caption.isNullOrBlank()) Text(caption.toString(), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                        if (enabled) Icon(if (playable) Icons.Rounded.PlayArrow
                            else Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
