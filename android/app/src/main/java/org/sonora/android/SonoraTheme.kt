package org.sonora.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Stable Sonora brand colors. Keep artwork-derived colors out of this palette;
 * artwork may tint immersive surfaces locally without changing app chrome.
 */
internal object SonoraColors {
    val Canvas = Color(0xFF101113)
    val Panel = Color(0xFF191A1D)
    val Raised = Color(0xFF222428)
    val Line = Color(0xFF303237)
    val Ink = Color(0xFFF2F1EF)
    val Muted = Color(0xFF9A9BA1)
    val Accent = Color(0xFF9B6BFF)
    val AccentSoft = Color(0xFF6D4BC3)
    val Teal = Color(0xFF42D6C5)
}

internal object SonoraSpacing {
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val Section = 24.dp
}

internal object SonoraCorners {
    val Small = 8.dp
    val Standard = 12.dp
    val Large = 18.dp
}

private val SonoraColorScheme = darkColorScheme(
    primary = SonoraColors.Accent,
    secondary = SonoraColors.Teal,
    onPrimary = SonoraColors.Canvas,
    background = SonoraColors.Canvas,
    onBackground = SonoraColors.Ink,
    surface = SonoraColors.Panel,
    onSurface = SonoraColors.Ink,
    surfaceVariant = SonoraColors.Raised,
    onSurfaceVariant = SonoraColors.Muted,
    outline = SonoraColors.Line
)

private val SonoraTypography = Typography().let { base ->
    base.copy(
        headlineLarge = base.headlineLarge.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.8).sp
        ),
        headlineMedium = base.headlineMedium.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.45).sp
        ),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium)
    )
}

/** Applies Sonora's existing dark visual identity to Compose content. */
@Composable
internal fun SonoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SonoraColorScheme,
        typography = SonoraTypography,
        content = content
    )
}
