package org.sonora.android

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    val NavigationBarHeight = 60.dp
    val DockWidth = 560.dp
    val GlassChromeClearance = 88.dp
    val GlassChromeClearanceWithPlayer = 168.dp
}

internal object SonoraCorners {
    val Small = 8.dp
    val Standard = 12.dp
    val Large = 18.dp
}

private val SonoraColorScheme = darkColorScheme(
    primary = SonoraColors.Accent,
    secondary = SonoraColors.Accent,
    tertiary = SonoraColors.Accent,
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

/** Draw inside the source so even an empty library casts colour into the dock. */
@Composable
internal fun Modifier.sonoraBackdrop(): Modifier {
    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    return drawWithCache {
        val radius = size.minDimension.coerceAtLeast(1f)
        val overhead = Brush.radialGradient(
            listOf(accent.copy(alpha = .15f), accent.copy(alpha = 0f)),
            center = Offset(size.width * .18f, 0f), radius = radius * .92f
        )
        val reflection = Brush.radialGradient(
            listOf(secondary.copy(alpha = .12f), secondary.copy(alpha = 0f)),
            center = Offset(size.width, size.height), radius = radius
        )
        onDrawBehind {
            drawRect(SonoraColors.Canvas)
            drawRect(overhead)
            drawRect(reflection)
        }
    }
}

/** Inset the stroke by half its width so the highlight follows the clipped corners. */
internal fun Modifier.glassBorder(cornerRadius: Dp = SonoraCorners.Large): Modifier =
    drawWithCache {
        val inset = SonoraGlassTokens.glassHighlightInset.toPx()
        val radius = (cornerRadius.toPx() - inset).coerceAtLeast(0f)
        val edge = Brush.linearGradient(
            0f to Color.White.copy(alpha = .32f),
            .32f to SonoraGlassTokens.sonoraGlassHighlight,
            .68f to SonoraGlassTokens.sonoraGlassStroke,
            1f to Color.White.copy(alpha = .18f),
            end = Offset(size.width * .28f, size.height.coerceAtLeast(1f))
        )
        val sheen = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = .045f), Color.Transparent),
            endY = size.height.coerceAtLeast(1f)
        )
        onDrawWithContent {
            drawRoundRect(sheen, cornerRadius = CornerRadius(radius))
            drawContent()
            if (size.minDimension > 2 * inset) {
                drawRoundRect(
                    brush = edge,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - 2 * inset, size.height - 2 * inset),
                    cornerRadius = CornerRadius(radius),
                    style = Stroke(width = SonoraGlassTokens.glassStrokeWidth.toPx())
                )
            }
        }
    }

/** Inside a haze source, use its own ambient tint without sampling the source recursively. */
@Composable
internal fun Modifier.sonoraInsetPanel(radius: Dp = SonoraCorners.Large): Modifier {
    val base = MaterialTheme.colorScheme.primary.copy(alpha = .035f)
        .compositeOver(SonoraGlassTokens.sonoraGlassFillStrong)
    return clip(RoundedCornerShape(radius)).background(base).glassBorder(radius)
}

/** Source-backed frosted material with a deterministic dark fallback tint. */
@Composable
internal fun Modifier.sonoraGlassSurface(
    hazeState: HazeState,
    blurRadius: Dp = SonoraGlassTokens.glassBlurChrome,
    fill: Color = MaterialTheme.colorScheme.surface.copy(alpha = .83f),
    shape: Shape = androidx.compose.foundation.shape.RoundedCornerShape(SonoraCorners.Large),
    borderCornerRadius: Dp = SonoraCorners.Large
): Modifier = this
    .clip(shape)
    .hazeEffect(
        state = hazeState,
        style = HazeStyle(
            backgroundColor = MaterialTheme.colorScheme.background,
            tints = listOf(
                HazeTint(fill),
                HazeTint(MaterialTheme.colorScheme.primary.copy(alpha = SonoraGlassTokens.glassAccentTintAlpha))
            ),
            blurRadius = blurRadius,
            noiseFactor = SonoraGlassTokens.glassNoiseFactor,
            fallbackTint = HazeTint(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.06f).compositeOver(MaterialTheme.colorScheme.surface)
            )
        )
    )
    .glassBorder(borderCornerRadius)


/** Configurable liquid-glass material with restrained reflection and refractive rim cues. */
internal fun Modifier.sonoraLiquidGlass(
    opacity: Float = 0.76f,
    reflections: Boolean = true,
    refraction: Boolean = true,
    radius: Dp = SonoraCorners.Large
): Modifier {
    val alpha = opacity.coerceIn(0.48f, 0.96f)
    return clip(RoundedCornerShape(radius))
        .background(SonoraGlassTokens.sonoraGlassFill.copy(alpha = alpha))
        .drawWithCache {
            val diagonal = Brush.linearGradient(
                0f to Color.White.copy(alpha = if (reflections) 0.105f else 0f),
                0.22f to Color.White.copy(alpha = if (reflections) 0.025f else 0f),
                0.55f to Color.Transparent,
                1f to Color.White.copy(alpha = if (reflections) 0.035f else 0f),
                start = Offset(0f, 0f), end = Offset(size.width, size.height)
            )
            val rim = Brush.linearGradient(
                0f to Color.White.copy(alpha = if (refraction) 0.30f else 0f),
                0.28f to Color.White.copy(alpha = if (refraction) 0.035f else 0f),
                0.72f to Color.Transparent,
                1f to Color.White.copy(alpha = if (refraction) 0.16f else 0f),
                start = Offset(0f, 0f), end = Offset(size.width, size.height)
            )
            val radiusPx = radius.toPx()
            onDrawWithContent {
                drawContent()
                if (reflections) drawRoundRect(diagonal, cornerRadius = CornerRadius(radiusPx))
                if (refraction && size.minDimension > 2f) {
                    drawRoundRect(rim, cornerRadius = CornerRadius(radiusPx),
                        style = Stroke(width = 1.dp.toPx()))
                }
            }
        }
        .glassBorder(radius)
}

/** Uses the device wallpaper/system accent on Android 12+, with a neutral fallback. */
@Composable
internal fun SonoraTheme(accentOverride: Color? = null, content: @Composable () -> Unit) {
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
    val resolvedScheme = accentOverride?.let { accent -> colorScheme.copy(primary = accent, secondary = accent, tertiary = accent) } ?: colorScheme
    MaterialTheme(
        colorScheme = resolvedScheme,
        typography = SonoraTypography,
        content = content
    )
}
