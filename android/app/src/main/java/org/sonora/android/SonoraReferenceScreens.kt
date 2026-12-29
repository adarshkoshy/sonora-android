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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

@Composable
internal fun SonoraSettings(
    hasPermission: Boolean,
    trackCount: Int,
    onOpenMornyeDownloads: () -> Unit = {},
    onOpenEcho: () -> Unit = {},
    onSessions: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    var search by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    val groups = listOf(
        listOf("Appearance", Icons.Rounded.Palette, "Theme, colors and layout", null),
        listOf("Playback", Icons.Rounded.PlayCircle, "Player behavior and audio", onSessions),
        listOf("Lyrics", Icons.Rounded.Subtitles, "Lyrics display and synchronization", null),
        listOf("Podcasts and audiobooks", Icons.Rounded.Podcasts, "Spoken audio preferences", null),
        listOf("Local Library", Icons.Rounded.MusicNote, if (hasPermission) "$trackCount tracks on this device" else "Audio access is not granted", null),
        listOf("Network storage", Icons.Rounded.Dns, "Connect remote music libraries", null),
        listOf("Mornye on other devices", Icons.Rounded.DesktopWindows, "Manage connected devices · Beta", onSessions),
        listOf("Download", Icons.Rounded.Download, "Manage provider downloads", onOpenMornyeDownloads),
        listOf("Extensions", Icons.Rounded.Extension, "Browse music extensions", onOpenEcho),
        listOf("Files & Folders", Icons.Rounded.FolderOpen, "Choose folders and file access", null),
        listOf("Metadata", Icons.Rounded.Sell, "Tags, artwork and track information", null),
        listOf("App", Icons.Rounded.Tune, "Application preferences", null),
        listOf("Notifications and widgets", Icons.Rounded.Notifications, "Playback notifications and widgets", null),
        listOf("Lock screen", Icons.Rounded.Lock, "Lock-screen playback controls", null),
        listOf("Storage & Cache", Icons.Rounded.Storage, "Manage cached data", null),
        listOf("Backup & Restore", Icons.Rounded.History, "Back up and restore settings", null),
        listOf("Logs", Icons.Rounded.Description, "Diagnostics and application logs", null),
        listOf("Support Development", Icons.Rounded.FavoriteBorder, "Support the project", null),
        listOf("About", Icons.Rounded.Info, "Version ${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}", null)
    )
    val visible = groups.filter { (title, _, detail, _) ->
        search.isBlank() || title.toString().contains(search, true) || detail.toString().contains(search, true)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", Modifier.weight(1f), fontSize = 27.sp, fontWeight = FontWeight.Bold)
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
                    val title = entry[0] as String
                    val icon = entry[1] as ImageVector
                    val detail = entry[2] as String
                    @Suppress("UNCHECKED_CAST")
                    val action = entry[3] as (() -> Unit)?
                    SettingsInfoRow(icon, title, detail, "", onClick = action)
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
