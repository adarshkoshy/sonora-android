package org.sonora.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag

@Composable
internal fun SonoraSessions() {
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp)
            .padding(bottom = SonoraSpacing.GlassChromeClearanceWithPlayer),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        SonoraPageHeader("Listen together", "Sessions")
        Box(Modifier.sonoraInsetPanel()) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.size(68.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = .12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Groups, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                }
                Text("Listen in sync", fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                Text(
                    "Shared listening will let you and your friends experience the same queue together.",
                    color = SonoraColors.Muted,
                    fontSize = 13.sp
                )
                HorizontalDivider(color = SonoraColors.Line)
                SessionStatusRow("Session hosting", "Not available in this build")
                SessionStatusRow("Invitations", "Not connected")
                SessionStatusRow("Synchronized playback", "Requires a session service")
            }
        }
        Text(
            "Your personal playback is unaffected. Sessions will appear here when the Android session service is integrated.",
            color = SonoraColors.Muted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SessionStatusRow(title: String, status: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(status, Modifier.weight(1f), color = SonoraColors.Muted, fontSize = 12.sp)
    }
}

private data class SonoraSettingItem(
    val title: String,
    val icon: ImageVector,
    val detail: String,
    val action: (() -> Unit)? = null
)

@Composable
internal fun SonoraSettings(
    hasPermission: Boolean,
    trackCount: Int,
    onlineMode: Boolean,
    onOnlineModeChange: () -> Unit,
    onOpenMornyeDownloads: () -> Unit = {},
    onOpenEcho: () -> Unit = {},
    onSessions: () -> Unit = {},
    onAppearance: () -> Unit = {},
    onPlayback: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    var search by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    val groups = listOf(
        SonoraSettingItem("Search source", Icons.Rounded.Cloud,
            if (onlineMode) "Online · Echo search and browsing enabled" else "Local · Echo search and browsing hidden",
            onOnlineModeChange),
        SonoraSettingItem("Appearance", Icons.Rounded.Palette, "Theme, colors and layout", onAppearance),
        SonoraSettingItem("Playback", Icons.Rounded.PlayCircle, "Player behavior and audio", onPlayback),
        SonoraSettingItem("Lyrics", Icons.Rounded.Subtitles, "Lyrics display and synchronization"),
        SonoraSettingItem("Podcasts and audiobooks", Icons.Rounded.Podcasts, "Spoken audio preferences"),
        SonoraSettingItem("Local Library", Icons.Rounded.MusicNote, if (hasPermission) "$trackCount tracks on this device" else "Audio access is not granted"),
        SonoraSettingItem("Network storage", Icons.Rounded.Dns, "Connect remote music libraries"),
        SonoraSettingItem("Mornye on other devices", Icons.Rounded.DesktopWindows, "Manage connected devices · Beta", onSessions),
        SonoraSettingItem("Download", Icons.Rounded.Download, "Manage provider downloads", onOpenMornyeDownloads),
        SonoraSettingItem(
            "Extensions", Icons.Rounded.Extension,
            if (onlineMode) "Browse installed Echo music extensions" else "Switch Search source to Online to browse Echo",
            if (onlineMode) onOpenEcho else null
        ),
        SonoraSettingItem("Files & Folders", Icons.Rounded.FolderOpen, "Choose folders and file access"),
        SonoraSettingItem("Metadata", Icons.Rounded.Sell, "Tags, artwork and track information"),
        SonoraSettingItem("App", Icons.Rounded.Tune, "Application preferences"),
        SonoraSettingItem("Notifications and widgets", Icons.Rounded.Notifications, "Playback notifications and widgets"),
        SonoraSettingItem("Lock screen", Icons.Rounded.Lock, "Lock-screen playback controls"),
        SonoraSettingItem("Storage & Cache", Icons.Rounded.Storage, "Manage cached data"),
        SonoraSettingItem("Backup & Restore", Icons.Rounded.History, "Back up and restore settings"),
        SonoraSettingItem("Logs", Icons.Rounded.Description, "Diagnostics and application logs"),
        SonoraSettingItem("Support Development", Icons.Rounded.FavoriteBorder, "Support the project"),
        SonoraSettingItem("About", Icons.Rounded.Info, "Version ${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}")
    )
    val visible = groups.filter {
        search.isBlank() || it.title.contains(search, true) || it.detail.contains(search, true)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", Modifier.weight(1f).testTag("settings-screen-title"), fontSize = 27.sp, fontWeight = FontWeight.Bold)
            androidx.compose.material3.IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, "Close settings")
            }
        }
        androidx.compose.material3.OutlinedTextField(
            value = search, onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search settings") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(28.dp)
        )
        Row(
            Modifier.fillMaxWidth().background(SonoraColors.Raised, RoundedCornerShape(24.dp))
                .clickable(onClick = onSessions).padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(54.dp).background(SonoraColors.Canvas, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Person, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Set up your profile", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Eclectic · Night owl", color = SonoraColors.Muted, fontSize = 13.sp)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = SonoraColors.Muted)
        }
        visible.chunked(4).forEach { entries ->
            SettingsGroup {
                entries.forEachIndexed { index, entry ->
                    SettingsInfoRow(entry.icon, entry.title, entry.detail, "", onClick = entry.action)
                    if (index != entries.lastIndex) SettingsDivider()
                }
            }
        }
        Text(
            "Local library: " + if (hasPermission) "audio access available" else "audio access required",
            color = SonoraColors.Muted, fontSize = 11.sp,
            modifier = Modifier.padding(bottom = SonoraSpacing.GlassChromeClearanceWithPlayer)
        )
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Box(Modifier.sonoraInsetPanel()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) { content() }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(color = SonoraColors.Line)
}

@Composable
private fun SettingsInfoRow(
    icon: ImageVector,
    title: String,
    detail: String,
    status: String,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp)
            .testTag("settings-row-" + title.lowercase().replace(" ", "-"))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val tint = when (title) {
            "Appearance" -> Color(0xffc77bd6)
            "Playback" -> Color(0xff9292e8)
            "Lyrics" -> Color(0xff65c7d0)
            "Podcasts and audiobooks" -> Color(0xffe28b73)
            "Local Library" -> Color(0xff69b8e7)
            "Network storage" -> Color(0xff91a6aa)
            "Mornye on other devices" -> Color(0xffad83d5)
            "Download" -> Color(0xff7acb91)
            "Extensions" -> Color(0xff65c7b0)
            "Files & Folders" -> Color(0xffe2b36e)
            "Metadata" -> Color(0xffe3c15e)
            "Notifications and widgets" -> Color(0xffd97988)
            "Lock screen" -> Color(0xff9292e8)
            "Storage & Cache" -> Color(0xff9292e8)
            "Backup & Restore" -> Color(0xff65c7b0)
            "Support Development" -> Color(0xffd979aa)
            else -> SonoraColors.Muted
        }
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = SonoraColors.Ink)
            if (detail.isNotBlank()) Text(detail, color = SonoraColors.Muted, fontSize = 11.sp, maxLines = 1)
        }
        if (status.isNotBlank()) Text(status, color = SonoraColors.Muted, fontSize = 10.sp)
        Icon(Icons.Rounded.ChevronRight, null, tint = SonoraColors.Muted)
    }
}


@Composable
internal fun SonoraAppearanceSettings(
    selectedAccent: String,
    onAccentChanged: (String) -> Unit,
    glassOpacity: Float,
    onGlassOpacityChanged: (Float) -> Unit,
    glassReflections: Boolean,
    onGlassReflectionsChanged: (Boolean) -> Unit,
    glassRefraction: Boolean,
    onGlassRefractionChanged: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .padding(bottom = SonoraSpacing.GlassChromeClearanceWithPlayer),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, "Back to settings")
            }
            Text("Appearance", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        }
        Text("Theme accent", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text("Choose whether Sonora follows your device wallpaper colors or uses its neutral accent.", color = SonoraColors.Muted, fontSize = 13.sp)
        Text("Liquid Glass", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text("Configure the glass material used by Echo extension surfaces and preview. Changes are saved on this device.", color = SonoraColors.Muted, fontSize = 13.sp)
        SettingsGroup {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Surface opacity", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text("${(glassOpacity * 100).toInt()}%", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                androidx.compose.material3.Slider(
                    value = glassOpacity,
                    onValueChange = onGlassOpacityChanged,
                    valueRange = 0.48f..0.96f
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Light reflections", fontWeight = FontWeight.Medium)
                        Text("Subtle highlights across the glass surface", color = SonoraColors.Muted, fontSize = 11.sp)
                    }
                    androidx.compose.material3.Switch(checked = glassReflections, onCheckedChange = onGlassReflectionsChanged)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Edge refraction", fontWeight = FontWeight.Medium)
                        Text("Decorative refractive rim highlights", color = SonoraColors.Muted, fontSize = 11.sp)
                    }
                    androidx.compose.material3.Switch(checked = glassRefraction, onCheckedChange = onGlassRefractionChanged)
                }
                Box(
                    Modifier.fillMaxWidth().sonoraLiquidGlass(glassOpacity, glassReflections, glassRefraction)
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Liquid Glass preview", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        SettingsGroup {
            listOf("system" to "System colors", "neutral" to "Neutral accent").forEach { (value, label) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onAccentChanged(value) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(label, fontWeight = FontWeight.Medium)
                        Text(if (value == "system") "Use Android dynamic colors when available" else "Use Sonora's warm neutral palette", color = SonoraColors.Muted, fontSize = 11.sp)
                    }
                    androidx.compose.material3.RadioButton(selected = selectedAccent == value, onClick = { onAccentChanged(value) })
                }
            }
        }
    }
}

@Composable
internal fun SonoraPlaybackSettings(
    playbackSpeed: Float,
    onPlaybackSpeedChanged: (Float) -> Unit,
    onBack: () -> Unit,
) {
    val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .padding(bottom = SonoraSpacing.GlassChromeClearanceWithPlayer),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, "Back to settings")
            }
            Text("Playback", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        }
        SettingsGroup {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Playback speed", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text("Applies to local Media3 playback and is saved on this device.", color = SonoraColors.Muted, fontSize = 12.sp)
                Text(String.format(java.util.Locale.ROOT, "%.2fx", playbackSpeed), color = MaterialTheme.colorScheme.primary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                speeds.chunked(3).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.forEach { speed ->
                            val selected = kotlin.math.abs(playbackSpeed - speed) < 0.001f
                            androidx.compose.material3.FilterChip(
                                selected = selected,
                                onClick = { onPlaybackSpeedChanged(speed) },
                                label = { Text(String.format(java.util.Locale.ROOT, "%.2fx", speed)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SourceShortcut(
    modifier: Modifier,
    title: String,
    action: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier.sonoraInsetPanel().clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(action, color = SonoraColors.Ink.copy(alpha = .74f), fontSize = 12.sp)
        }
    }
}
