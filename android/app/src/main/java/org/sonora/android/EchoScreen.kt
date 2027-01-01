package org.sonora.android

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.sonora.android.echo.EchoPackage
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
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
    var showSettings by remember { mutableStateOf(false) }
    var showExtensions by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val glassPrefs = remember {
        context.getSharedPreferences("sonora_library", android.content.Context.MODE_PRIVATE)
    }
    var glassOpacity by remember {
        mutableFloatStateOf(glassPrefs.getFloat("glass_opacity", 0.76f).coerceIn(0.48f, 0.96f))
    }
    var glassReflections by remember { mutableStateOf(glassPrefs.getBoolean("glass_reflections", true)) }
    var glassRefraction by remember { mutableStateOf(glassPrefs.getBoolean("glass_refraction", true)) }
    val activeExtension = state.path.getOrNull(1)
    fun back() {
        if (state.path.size > 1) model.browse(state.path.dropLast(1)) else onExit()
    }
    BackHandler { back() }
    LaunchedEffect(Unit) {
        // Each entry from Settings opens the Echo catalog root, not the last nested folder.
        if (!state.installing) model.browse(emptyList())
    }
    Column(Modifier.fillMaxSize().testTag("destination-echo").padding(horizontal = 16.dp).imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::back) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back from Echo")
            }
            Column(Modifier.weight(1f)) {
                TextButton(
                    onClick = { showExtensions = true },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                    enabled = state.installedExtensions.isNotEmpty()
                ) {
                    Text(activeExtension?.title ?: "Music Extensions",
                        style = MaterialTheme.typography.titleLarge, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.ExpandMore, "Switch music extension")
                }
                if (activeExtension != null) Text("Echo music provider",
                    Modifier.padding(start = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = { model.browse() }, enabled = !state.loading) {
                Icon(Icons.Rounded.Refresh, "Refresh Echo")
            }
            IconButton(onClick = { showSettings = true }) {
                Icon(Icons.Rounded.Settings, "Extension settings")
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
                    Column(Modifier.fillMaxWidth().sonoraLiquidGlass(glassOpacity, glassReflections, glassRefraction).padding(16.dp)) {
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
                        Modifier.fillMaxWidth().sonoraLiquidGlass(glassOpacity, glassReflections, glassRefraction)
                            .clickable(enabled = enabled) {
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

    if (showExtensions) {
        AlertDialog(
            onDismissRequest = { showExtensions = false },
            title = { Text("Music Extensions") },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 420.dp)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    state.installedExtensions.forEach { extension ->
                        val id = extension.mediaId.removePrefix("root/")
                        val name = extension.mediaMetadata.title?.toString() ?: id
                        val selected = activeExtension?.id == extension.mediaId
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .35f))
                                .clickable {
                                    showExtensions = false
                                    model.selectExtension(id, name)
                                }.padding(horizontal = 12.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.MusicNote, null,
                                tint = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(name, Modifier.weight(1f), fontWeight = if (selected)
                                FontWeight.Bold else FontWeight.Medium)
                            if (selected) Icon(Icons.Rounded.Check, "Active extension",
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = glassOpacity),
            confirmButton = { TextButton(onClick = { showExtensions = false }) { Text("Done") } }
        )
    }

    if (showSettings) {
        EchoSettingsDialog(
            extensionName = state.path.getOrNull(1)?.title ?: "Echo",
            onDismiss = { showSettings = false },
            onManageExtensions = {
                showSettings = false
                onSwitch()
            },
            glassOpacity = glassOpacity,
            glassReflections = glassReflections,
            glassRefraction = glassRefraction,
            onGlassOpacityChange = {
                glassOpacity = it
                glassPrefs.edit().putFloat("glass_opacity", it).apply()
            },
            onGlassReflectionsChange = {
                glassReflections = it
                glassPrefs.edit().putBoolean("glass_reflections", it).apply()
            },
            onGlassRefractionChange = {
                glassRefraction = it
                glassPrefs.edit().putBoolean("glass_refraction", it).apply()
            }
        )
    }
}

@Composable
private fun EchoSettingsDialog(
    extensionName: String,
    onDismiss: () -> Unit,
    onManageExtensions: () -> Unit,
    glassOpacity: Float,
    glassReflections: Boolean,
    glassRefraction: Boolean,
    onGlassOpacityChange: (Float) -> Unit,
    onGlassReflectionsChange: (Boolean) -> Unit,
    onGlassRefractionChange: (Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Echo settings", fontWeight = FontWeight.Bold)
                Text(extensionName, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 440.dp)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Host appearance", color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("These controls affect Sonora's Echo surfaces, not the provider's own playback preferences.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
                Text("Surface opacity · " + (glassOpacity * 100).toInt() + "%",
                    style = MaterialTheme.typography.labelMedium)
                Slider(value = glassOpacity, onValueChange = onGlassOpacityChange,
                    valueRange = 0.48f..0.96f)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Light reflections", fontWeight = FontWeight.Medium)
                        Text("Directional sheen on Echo glass surfaces.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(glassReflections, onGlassReflectionsChange)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Edge refraction", fontWeight = FontWeight.Medium)
                        Text("Visual rim highlights; not physical background distortion.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(glassRefraction, onGlassRefractionChange)
                }
                Column(Modifier.fillMaxWidth().sonoraLiquidGlass(
                    glassOpacity, glassReflections, glassRefraction
                ).padding(14.dp)) {
                    Text("Material preview", fontWeight = FontWeight.SemiBold)
                    Text("Echo · Now playing · Library",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .45f))
                Text("Provider settings and accounts",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(
                    "The current Echo host bridge does not expose this extension's settings schema or account capability/state. Provider controls are withheld until those runtime APIs are available; no local-only settings or account state are substituted.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(onClick = onManageExtensions, modifier = Modifier.fillMaxWidth()) {
                    Text("Manage extensions")
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = glassOpacity),
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}
