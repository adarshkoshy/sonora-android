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
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.CloudOff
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
    onAccount: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SonoraPageHeader("Make it yours", "Settings", uppercaseEyebrow = false)
        if (BuildConfig.SONORA_API_BASE_URL.isNotEmpty()) {
            SettingsInfoRow(Icons.Rounded.Person, "Account", "Sign in or manage connected devices", "OPEN", onClick = onAccount)
        }
        SettingsSectionTitle("LIBRARY & SOURCES")
        SettingsGroup {
            SettingsInfoRow(
                Icons.Rounded.FolderOpen,
                "Local files",
                if (hasPermission) "$trackCount tracks indexed on this device" else "Grant audio access to scan this device",
                if (hasPermission) "AVAILABLE" else "PERMISSION"
            )
            SettingsDivider()
            SettingsInfoRow(
                Icons.Rounded.Extension,
                "Echo extensions",
                "Browse installed music extensions",
                "OPEN",
                onClick = onOpenEcho,
            )
            SettingsDivider()
            SettingsInfoRow(
                Icons.Rounded.CloudDownload,
                "Mornye downloads",
                "Install providers and manage downloads",
                "OPEN",
                onClick = onOpenMornyeDownloads,
            )
        }

        SettingsSectionTitle("PLAYBACK & AUDIO")
        SettingsGroup {
            SettingsInfoRow(Icons.Rounded.Groups, "Sessions", "Shared listening", "OPEN", onClick = onSessions)
            SettingsDivider()
            SettingsInfoRow(Icons.Rounded.GraphicEq, "Equalizer", "Android equalizer integration is not implemented", "UNAVAILABLE")
            SettingsDivider()
            SettingsInfoRow(Icons.Rounded.HighQuality, "Audio quality", "Local files use their encoded source quality", "AUTOMATIC")
            SettingsDivider()
            SettingsInfoRow(Icons.Rounded.Speaker, "Audio output", "Choose an output using Android system media controls", "SYSTEM")
            SettingsDivider()
            SettingsInfoRow(Icons.Rounded.Timer, "Sleep timer", "Service command integration is not present in this build", "UNAVAILABLE")
        }

        SettingsSectionTitle("APPEARANCE")
        SettingsGroup {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(38.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Settings, null, tint = MaterialTheme.colorScheme.onPrimary)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Accent color", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text(
                        "Uses your wallpaper on Android 12 and newer",
                        color = SonoraColors.Muted,
                        fontSize = 11.sp
                    )
                }
                Text("SYSTEM", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
            }
            SettingsDivider()
            SettingsInfoRow(
                Icons.Rounded.Info,
                "Liquid Glass",
                "Frosted navigation and playback surfaces adapt to your system accent",
                "ON"
            )
        }

        SettingsSectionTitle("ABOUT")
        SettingsGroup {
            SettingsInfoRow(Icons.Rounded.MusicNote, "Sonora for Android", "A local-first music player", "PREVIEW")
            SettingsDivider()
            SettingsInfoRow(Icons.Rounded.Info, "Version", "${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}", "BUILD")
        }
        Text(
            "Unavailable items are informational only. They will become interactive when their Android services are integrated.",
            color = SonoraColors.Muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(bottom = SonoraSpacing.GlassChromeClearanceWithPlayer)
        )
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        title,
        color = SonoraColors.Muted,
        fontSize = 10.sp,
        letterSpacing = 1.5.sp,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Box(Modifier.sonoraInsetPanel()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            content()
        }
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
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).background(
                if (onClick != null) MaterialTheme.colorScheme.primary.copy(alpha = .12f) else SonoraColors.Raised,
                RoundedCornerShape(SonoraCorners.Standard)
            ),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = if (onClick != null) MaterialTheme.colorScheme.primary else SonoraColors.Muted,
                modifier = Modifier.size(20.dp))
        }
        Column(
            Modifier.weight(1f).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = SonoraColors.Ink)
            Text(detail, color = SonoraColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Text(
            status,
            color = if (onClick != null) MaterialTheme.colorScheme.primary else SonoraColors.Muted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.45.sp
        )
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
