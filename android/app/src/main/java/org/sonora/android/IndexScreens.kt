package org.sonora.android

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.sonora.android.echo.EchoPackage
import org.sonora.android.mornye.MornyeProviderCatalogViewModel

/**
 * Library and extension-repository destinations share the app-wide Sonora
 * palette, wallpaper accent and typography. Do not create a separate light
 * Material theme here: these screens are part of the same dark Liquid Glass UI.
 */
@Composable
internal fun IndexTheme(content: @Composable () -> Unit) {
    SonoraTheme(content = content)
}

@Composable
internal fun EchoSwitch(onClick: () -> Unit) {
    IconButton(onClick, Modifier.background(MaterialTheme.colorScheme.onBackground.copy(.055f), CircleShape)) {
        Icon(Icons.Rounded.Person, "Switch Echo extension", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun EchoChooser(state: EchoState, dismiss: () -> Unit, choose: (String?) -> Unit) {
    val context = LocalContext.current
    val installed = remember(context) {
        EchoPackage.entries.filter { it.file(context).isFile }.map { it.id to it.label } +
            org.sonora.android.echo.EchoDynamicPackages.installed(context).map { it.id to it.label }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Music Extensions")
                Text("Choose the service Sonora should browse.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                installed.forEach { (id, label) ->
                    val selected = state.path.getOrNull(1)?.id == "root/$id"
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = .12f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f))
                            .clickable(enabled = !state.installing) { choose(id) }
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Extension, null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(label, Modifier.weight(1f).padding(start = 12.dp),
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                        if (selected) Icon(Icons.Rounded.CheckCircle, "Active extension",
                            tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (installed.isEmpty()) {
                    Text("No Echo extensions are installed. Add one from Extension Repo.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { choose(null) }, enabled = !state.installing) {
                Text("Manage extensions")
            }
        },
        dismissButton = { TextButton(dismiss) { Text("Close") } }
    )
}

@Composable
private fun IndexHeader(title: String, switch: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        actions()
        EchoSwitch(switch)
    }
}

@Composable
internal fun LibraryIndex(
    tracks: List<AudioTrack>, hasPermission: Boolean, onSwitch: () -> Unit, search: () -> Unit,
    choose: (SonoraLibrarySection) -> Unit, downloads: () -> Unit, open: () -> Unit,
    play: (AudioTrack) -> Unit
) = IndexTheme {
    val rows = listOf(
        "Playlists" to Icons.Rounded.PlaylistAdd, "Artists" to Icons.Outlined.Mic,
        "Albums" to Icons.Outlined.Album, "Songs" to Icons.Rounded.MusicNote,
        "Genres" to Icons.Rounded.GraphicEq, "Folders" to Icons.Outlined.Folder,
        "Downloads" to Icons.Outlined.DownloadForOffline, "Open audio" to Icons.Rounded.FolderOpen
    )
    val recent = remember(tracks) { tracks.sortedByDescending { it.added } }
    var menu by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 18.dp),
        contentPadding = PaddingValues(bottom = 160.dp)) {
        item {
            IndexHeader("Library", onSwitch) {
                Box {
                    Row(Modifier.padding(end = 8.dp).border(1.dp, LocalContentColor.current.copy(.11f), CircleShape)) {
                        IconButton(search) { Icon(Icons.Rounded.Search, "Search library") }
                        IconButton({ menu = true }) { Icon(Icons.Rounded.FormatListBulleted, "Library options") }
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Favorites") }, { menu = false; choose(SonoraLibrarySection.Favorites) })
                    }
                }
            }
        }
        items(rows) { (label, icon) ->
            Row(Modifier.fillMaxWidth().clickable {
                when (label) {
                    "Downloads" -> downloads()
                    "Open audio" -> open()
                    else -> choose(SonoraLibrarySection.valueOf(label))
                }
            }.heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(25.dp))
                Text(label, Modifier.weight(1f).padding(start = 13.dp), fontSize = 17.sp)
                if (label != "Open audio") Icon(Icons.Rounded.ChevronRight, null, tint = LocalContentColor.current.copy(.35f))
            }
            HorizontalDivider(Modifier.padding(start = 38.dp), .5.dp, LocalContentColor.current.copy(.2f))
        }
        item {
            Spacer(Modifier.height(22.dp))
            Text("Recently Added", fontWeight = FontWeight.Bold, fontSize = 22.sp)
            if (!hasPermission) {
                Text("Music access needed")
                Text("Allow audio access to see your local library.")
            } else if (recent.isEmpty()) Text("Your music will appear here.")
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(recent.take(20)) { track ->
                    Column(Modifier.width(126.dp).clickable { play(track) }.padding(top = 10.dp)) {
                        SonoraArtwork(track.artworkUri, null, Modifier.size(126.dp), 12.dp)
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }

}

@Composable
internal fun RepoPage(
    echo: EchoBrowserModel, echoState: EchoState, switch: () -> Unit,
    browse: () -> Unit, downloads: () -> Unit, settings: () -> Unit,
    onlineMode: Boolean
) = IndexTheme {
    val repos: ExtensionRepos = viewModel()
    val state by repos.state.collectAsStateWithLifecycle()
    val mornye: MornyeProviderCatalogViewModel = viewModel()
    val catalog by mornye.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var url by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<RepoEntry?>(null) }
    var pendingEcho by remember { mutableStateOf<Pair<RepoEntry, EchoReleaseAsset>?>(null) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val busy = catalog.installing || echoState.installing || state.loading
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 18.dp).imePadding()) {
        IndexHeader("Extension Repo", switch)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 144.dp),
            verticalArrangement = if (state.sources.isEmpty()) Arrangement.Center else Arrangement.Top,
            horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Outlined.Extension, null, Modifier.size(62.dp), tint = LocalContentColor.current.copy(.55f))
                    Spacer(Modifier.height(24.dp))
                    Text("Add Extension Repository", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Spacer(Modifier.height(24.dp))
                    OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Link, null) }, placeholder = { Text("Repository URL") },
                        shape = CircleShape, colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = LocalContentColor.current.copy(.085f),
                            unfocusedBorderColor = LocalContentColor.current.copy(.15f)))
                    Spacer(Modifier.height(16.dp))
                    Button({ focus.clearFocus(); repos.add(url) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy,
                        shape = RoundedCornerShape(13.dp)) {
                        Icon(Icons.Rounded.Add, null)
                        Text("Add Repository", fontWeight = FontWeight.SemiBold)
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row {
                        TextButton(onClick = browse, enabled = onlineMode) { Text("Open Echo") }
                        TextButton(downloads) { Text("Downloads") }
                        TextButton(settings) { Text("Settings") }
                    }
                    if (!onlineMode) Text("Switch Search source to Online to browse Echo extensions.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    Text("QUICK ADD CATALOGS", fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Start).padding(top = 10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                focus.clearFocus()
                                repos.add("https://raw.githubusercontent.com/mornyeapp/Mornye-Extension/main/registry.json")
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) { Text("Mornye registry") }
                        OutlinedButton(
                            onClick = {
                                focus.clearFocus()
                                repos.add("https://raw.githubusercontent.com/itsmechinmoy/echo-extensions/main/echo_extensions.json")
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) { Text("Echo catalog") }
                    }
                }
            }
            item {
                (catalog.error ?: catalog.message ?: echoState.error)?.let { Text(it) }
            }
            state.sources.forEach { (source, entries) ->
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Uri.parse(source).host.orEmpty(), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        IconButton({ repos.add(source) }, enabled = !busy) { Icon(Icons.Rounded.Refresh, "Refresh repository") }
                        IconButton({ repos.remove(source) }, enabled = !busy) { Icon(Icons.Rounded.DeleteOutline, "Remove repository") }
                    }
                }
                items(entries) { entry ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(entry.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            if (entry.sourceKind == "echo") {
                                val releaseKey = entry.releaseMetadataUrl
                                val releaseAssets = state.echoReleases[releaseKey].orEmpty()
                                TextButton(
                                    onClick = { repos.resolveEchoRelease(entry) },
                                    enabled = !busy && releaseKey !in state.resolvingEcho
                                ) {
                                    Text(if (releaseKey in state.resolvingEcho) "Checking…" else if (releaseAssets.isEmpty()) "Check release" else "Refresh release")
                                }
                                TextButton(onClick = browse, enabled = onlineMode) { Text("Open Echo") }
                            } else if (entry.digest.isBlank() || entry.packageUrl.isBlank()) {
                                Text("Not installable", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp)
                            } else {
                                OutlinedButton({ pending = entry }, enabled = !busy) { Text("Install Mornye") }
                            }
                        }
                        val metadata = listOf(entry.category, entry.version.takeIf { it.isNotBlank() }?.let { "v$it" })
                            .filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
                        if (metadata.isNotBlank()) Text(metadata, color = MaterialTheme.colorScheme.primary, fontSize = 10.sp)
                        if (entry.description.isNotBlank()) Text(entry.description, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp)
                        if (entry.tags.isNotEmpty()) Text(entry.tags.joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                        if (entry.sourceKind == "echo") {
                            val releaseKey = entry.releaseMetadataUrl
                            val releaseAssets = state.echoReleases[releaseKey].orEmpty()
                            Text("Release assets are downloaded only with published SHA-256 checksums and are installed only when the APK manifest matches the selected catalog ID and declares Echo music support.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                            state.echoReleaseErrors[releaseKey]?.let {
                                Text(it, color = MaterialTheme.colorScheme.error, fontSize = 10.sp)
                            }
                            releaseAssets.forEach { asset ->
                                Column(Modifier.fillMaxWidth().padding(start = 12.dp, top = 5.dp)) {
                                    Text(asset.name, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                                    Text("Release ${asset.tag} · ${asset.sizeBytes / 1024} KiB",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            if (asset.isDigestPinned) "SHA-256 published · manifest verification required"
                                            else "No SHA-256 digest · not installable",
                                            Modifier.weight(1f),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 10.sp,
                                        )
                                        if (asset.isDigestPinned && entry.identifier.isNotBlank() && entry.category.equals("music", ignoreCase = true)) {
                                            OutlinedButton(
                                                onClick = { pendingEcho = entry to asset },
                                                enabled = !busy && !echoState.installing,
                                            ) { Text("Install Echo") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pending?.let { entry ->
        AlertDialog({ pending = null }, title = { Text("Install " + entry.name + "?") },
            text = { Text("Only install extensions you trust. They can use Sonora’s permissions.\n\n" + entry.url +
                if (entry.digest.isBlank()) "\n\nNo checksum supplied." else "") },
            confirmButton = { TextButton({
                pending = null
                if (entry.echo != null) echo.install(entry.echo)
                else mornye.installPackage(context, Uri.parse(entry.packageUrl.ifBlank { entry.url }), entry.digest, entry.identifier)
            }) { Text("Install") } }, dismissButton = { TextButton({ pending = null }) { Text("Cancel") } })
    }
    pendingEcho?.let { (entry, asset) ->
        AlertDialog(
            onDismissRequest = { pendingEcho = null },
            title = { Text("Install ${entry.name}?") },
            text = {
                Text(
                    "Sonora will verify the release SHA-256 digest, APK manifest extension ID, declared Echo music feature and implementation class before loading this package. Extensions run with Sonora's permissions. Install only from developers you trust.\n\n" +
                        asset.name + "\nRelease ${asset.tag}\nSHA-256: ${asset.sha256}"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingEcho = null
                    echo.installRelease(asset, entry.identifier, entry.name, entry.releaseMetadataUrl)
                }) { Text("Install verified package") }
            },
            dismissButton = { TextButton(onClick = { pendingEcho = null }) { Text("Cancel") } },
        )
    }
}
