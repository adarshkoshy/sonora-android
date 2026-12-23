package org.sonora.android

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Shape
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** Stable Sonora content and typography tokens. Wallpaper accents come from Material You. */
internal object SonoraColors {
    val Canvas = Color(0xFF101113)
    val Panel = Color(0xFF191A1D)
    val Raised = Color(0xFF222428)
    val Line = Color(0xFF303237)
    val Ink = Color(0xFFF2F1EF)
    val Muted = Color(0xFF9A9BA1)
    val Accent = Color(0xFFE5E0D7)
}

/** Centralized Liquid Glass material tokens. */
internal object SonoraGlassTokens {
    val sonoraGlassCanvas = Color(0xD9101113)
    val sonoraGlassFill = Color(0xB3191A1D)
    val sonoraGlassFillStrong = Color(0xBF191A1D)
    val sonoraGlassHighlight = Color(0x1AFFFFFF)
    val sonoraGlassStroke = Color(0x0FFFFFFF)
    val glassStrokeWidth = 1.dp
    val glassHighlightInset = 0.5.dp
    val glassBlurChrome = 24.dp
    val glassBlurPanel = 40.dp
    val glassBlurDialog = 48.dp
    const val glassAccentTintAlpha = 0.06f
    const val glassNoiseFactor = 0.08f
}

internal object SonoraSpacing {
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val Section = 24.dp
    val NavigationBarHeight = 68.dp
    val GlassChromeClearance = 88.dp
    val GlassChromeClearanceWithPlayer = 156.dp
}

internal object SonoraCorners {
    val Small = 8.dp
    val Standard = 12.dp
    val Large = 18.dp
}

private val SonoraColorScheme = darkColorScheme(
    primary = SonoraColors.Accent,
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

/** Draws a restrained perimeter stroke and the top-edge specular highlight. */
internal fun Modifier.glassBorder(cornerRadius: Dp = SonoraCorners.Large): Modifier =
    drawWithContent {
        drawContent()
        val radius = cornerRadius.toPx()
        drawRoundRect(
            color = SonoraGlassTokens.sonoraGlassStroke,
            cornerRadius = CornerRadius(radius),
            style = Stroke(width = SonoraGlassTokens.glassStrokeWidth.toPx())
        )
        drawLine(
            color = SonoraGlassTokens.sonoraGlassHighlight,
            start = Offset(radius, SonoraGlassTokens.glassHighlightInset.toPx()),
            end = Offset(size.width - radius, SonoraGlassTokens.glassHighlightInset.toPx()),
            strokeWidth = SonoraGlassTokens.glassStrokeWidth.toPx()
        )
    }

/** Source-backed frosted material with a deterministic dark fallback tint. */
@Composable
internal fun Modifier.sonoraGlassSurface(
    hazeState: HazeState,
    blurRadius: Dp = SonoraGlassTokens.glassBlurChrome,
    fill: Color = SonoraGlassTokens.sonoraGlassFill,
    shape: Shape = androidx.compose.foundation.shape.RoundedCornerShape(SonoraCorners.Large),
    borderCornerRadius: Dp = SonoraCorners.Large
): Modifier = this
    .clip(shape)
    .hazeEffect(
        state = hazeState,
        style = HazeStyle(
            backgroundColor = Color.Transparent,
            tints = listOf(
                HazeTint(fill),
                HazeTint(MaterialTheme.colorScheme.primary.copy(alpha = SonoraGlassTokens.glassAccentTintAlpha))
            ),
            blurRadius = blurRadius,
            noiseFactor = SonoraGlassTokens.glassNoiseFactor,
            fallbackTint = HazeTint(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.06f).compositeOver(SonoraGlassTokens.sonoraGlassCanvas)
            )
        )
    )
    .background(fill, shape)
    .glassBorder(borderCornerRadius)

/** Uses the device wallpaper/system accent on Android 12+, with a neutral fallback. */
@Composable
internal fun SonoraTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context).copy(
            background = SonoraColors.Canvas,
            onBackground = SonoraColors.Ink,
            surface = SonoraColors.Panel,
            onSurface = SonoraColors.Ink,
            surfaceVariant = SonoraColors.Raised,
            onSurfaceVariant = SonoraColors.Muted,
            outline = SonoraColors.Line
        )
    } else {
        SonoraColorScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SonoraTypography,
        content = content
    )
}
