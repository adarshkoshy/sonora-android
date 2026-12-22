package org.sonora.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SonoraSettings(
    hasPermission: Boolean,
    trackCount: Int,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SonoraColors.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
    ) {
        SonoraPageHeader(
            eyebrow = "Personalise your experience",
            title = "Settings",
            trailing = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back to Home", tint = SonoraColors.Ink)
                }
            }
        )

        Text(
            "LIBRARY",
            color = SonoraColors.Muted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.5.sp
        )
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            color = SonoraColors.Panel,
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = SonoraColors.Muted)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Music access", color = SonoraColors.Ink, fontWeight = FontWeight.Medium)
                    Text(
                        if (hasPermission) "$trackCount songs available on this device" else "Permission not granted",
                        color = SonoraColors.Muted,
                        fontSize = 12.sp
                    )
                }
                Text(
                    if (hasPermission) "Allowed" else "Off",
                    color = SonoraColors.Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Text(
            "ABOUT",
            modifier = Modifier.padding(top = 28.dp),
            color = SonoraColors.Muted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.5.sp
        )
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            color = SonoraColors.Panel,
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = SonoraColors.Muted)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sonora", color = SonoraColors.Ink, fontWeight = FontWeight.Medium)
                    Text(
                        "Version ${BuildConfig.VERSION_NAME}",
                        color = SonoraColors.Muted,
                        fontSize = 12.sp
                    )
                    Text(
                        "Build ${BuildConfig.BUILD_NUMBER} · ${BuildConfig.GIT_SHA}",
                        color = SonoraColors.Muted,
                        fontSize = 11.sp
                    )
                }
            }
        }
        Spacer(Modifier.padding(bottom = 24.dp))
    }
}
