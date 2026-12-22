package org.sonora.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared section heading used by Home and Library shelves. */
@Composable
internal fun SonoraShelfTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = SonoraColors.Ink)
        Text(subtitle, color = SonoraColors.Muted, fontSize = 12.sp)
    }
}

/** Consistent empty and permission states across the Android destinations. */
@Composable
internal fun SonoraEmptyState(title: String, message: String, icon: ImageVector) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 44.dp, horizontal = SonoraSpacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(58.dp).clip(CircleShape).background(SonoraColors.Panel),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = SonoraColors.Muted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = SonoraColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Spacer(Modifier.height(5.dp))
        Text(message, color = SonoraColors.Muted, fontSize = 13.sp)
    }
}
