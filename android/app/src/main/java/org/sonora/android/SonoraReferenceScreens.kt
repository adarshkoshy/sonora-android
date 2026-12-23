package org.sonora.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight

@Composable
internal fun SonoraSessions() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        SonoraPageHeader("Listen together", "Sessions")
        Surface(
            modifier = Modifier.sonoraGlass(shape = RoundedCornerShape(SonoraCorners.Large), emphasis = 1.1f),
            color = androidx.compose.ui.graphics.Color.Transparent,
            shape = RoundedCornerShape(SonoraCorners.Large),
            border = BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.Groups, null, tint = SonoraColors.Muted, modifier = Modifier.size(42.dp))
                Spacer(Modifier.size(14.dp))
                Text("Shared listening is not available yet", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "Hosting, invitations and synchronized playback require a session service that is not connected to this Android build.",
                    color = SonoraColors.Muted,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
internal fun SonoraSettings(hasPermission: Boolean, trackCount: Int) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SonoraPageHeader("App preferences", "Settings")
        Text("LIBRARY & SOURCES", color = SonoraColors.Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
        Surface(modifier = Modifier.sonoraGlass(shape = RoundedCornerShape(SonoraCorners.Standard)), color = androidx.compose.ui.graphics.Color.Transparent, shape = RoundedCornerShape(SonoraCorners.Standard)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.FolderOpen, null, tint = SonoraColors.Ink)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Local files", fontWeight = FontWeight.Medium)
                        Text(if (hasPermission) "$trackCount tracks indexed on this device" else "Audio permission required", color = SonoraColors.Muted, fontSize = 11.sp)
                    }
                    Text(if (hasPermission) "Available" else "Unavailable", color = SonoraColors.Muted, fontSize = 11.sp)
                }
                HorizontalDivider(color = SonoraColors.Line)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CloudOff, null, tint = SonoraColors.Muted)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Streaming providers", fontWeight = FontWeight.Medium)
                        Text("No provider accounts are connected in this Android build.", color = SonoraColors.Muted, fontSize = 11.sp)
                    }
                    Text("Unavailable", color = SonoraColors.Muted, fontSize = 10.sp)
                }
            }
        }
        Text("PLAYBACK & AUDIO", color = SonoraColors.Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
        Surface(modifier = Modifier.sonoraGlass(shape = RoundedCornerShape(SonoraCorners.Standard)), color = androidx.compose.ui.graphics.Color.Transparent, shape = RoundedCornerShape(SonoraCorners.Standard)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsCapabilityRow(Icons.Rounded.GraphicEq, "Equalizer", "No Android equalizer integration yet")
                HorizontalDivider(color = SonoraColors.Line)
                SettingsCapabilityRow(Icons.Rounded.HighQuality, "Audio quality", "Uses the quality provided by the local audio file")
                HorizontalDivider(color = SonoraColors.Line)
                SettingsCapabilityRow(Icons.Rounded.Speaker, "Audio output", "Managed by Android system audio routing")
                HorizontalDivider(color = SonoraColors.Line)
                SettingsCapabilityRow(Icons.Rounded.Timer, "Sleep timer", "Available in Now Playing · 15, 30, 45 or 60 minutes")
            }
        }
        Text("APPEARANCE", color = SonoraColors.Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
        Surface(modifier = Modifier.sonoraGlass(shape = RoundedCornerShape(SonoraCorners.Standard)), color = androidx.compose.ui.graphics.Color.Transparent, shape = RoundedCornerShape(SonoraCorners.Standard)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Settings, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Accent color", fontWeight = FontWeight.Medium)
                    Text("Follows your phone wallpaper on Android 12 and newer", color = SonoraColors.Muted, fontSize = 11.sp)
                }
                Text("System", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
            }
        }
        Text("ABOUT", color = SonoraColors.Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
        Surface(modifier = Modifier.sonoraGlass(shape = RoundedCornerShape(SonoraCorners.Standard)), color = androidx.compose.ui.graphics.Color.Transparent, shape = RoundedCornerShape(SonoraCorners.Standard)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Settings, null, tint = SonoraColors.Muted)
                Text("Sonora for Android", Modifier.weight(1f).padding(horizontal = 12.dp))
                Text("Preview", color = SonoraColors.Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun SettingsCapabilityRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = SonoraColors.Muted)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(detail, color = SonoraColors.Muted, fontSize = 11.sp)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = SonoraColors.Muted)
    }
}


@Composable
internal fun SonoraProviderQuickStatus(hasPermission: Boolean, trackCount: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("CONNECTED SOURCES", color = SonoraColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProviderQuickCard("Local files", if (hasPermission) "$trackCount tracks" else "Permission needed", hasPermission, Modifier.weight(1f))
            ProviderQuickCard("Spotify", "Not connected", false, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProviderQuickCard("Apple Music", "Not connected", false, Modifier.weight(1f))
            ProviderQuickCard("YouTube Music", "Not connected", false, Modifier.weight(1f))
        }
        Text("Streaming providers become available after their Android connectors are implemented.", color = SonoraColors.Muted, fontSize = 10.sp)
    }
}

@Composable
private fun ProviderQuickCard(title: String, detail: String, available: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.sonoraGlass(shape = RoundedCornerShape(12.dp), emphasis = if (available) 1.05f else 0.65f),
        color = androidx.compose.ui.graphics.Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent)
    ) {
        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (available) Icons.Rounded.FolderOpen else Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = if (available) SonoraColors.Teal else SonoraColors.Muted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(title, color = SonoraColors.Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            Text(detail, color = if (available) SonoraColors.Teal else SonoraColors.Muted, fontSize = 10.sp, maxLines = 1)
        }
    }
}
