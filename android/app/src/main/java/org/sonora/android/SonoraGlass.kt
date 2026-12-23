package org.sonora.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme

/**
 * Sonora's clean-room glass surface.
 *
 * It deliberately uses layered translucency and a restrained specular rim rather
 * than pretending that a foreground blur is a backdrop blur. A true backdrop
 * renderer can be introduced behind this stable surface API later.
 */
@Composable
internal fun Modifier.sonoraGlass(
    shape: Shape = RoundedCornerShape(16.dp),
    tint: Color = MaterialTheme.colorScheme.primary,
    emphasis: Float = 1f
): Modifier {
    val strength = emphasis.coerceIn(0f, 1.5f)
    val fill = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.105f * strength),
            tint.copy(alpha = 0.105f * strength),
            Color(0xFF171A22).copy(alpha = 0.58f),
            tint.copy(alpha = 0.045f * strength)
        )
    )
    val rim = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.30f),
            tint.copy(alpha = 0.16f * strength),
            Color.White.copy(alpha = 0.055f)
        )
    )
    return this
        .clip(shape)
        .background(fill, shape)
        .border(0.8.dp, rim, shape)
}

/** Glass card container for settings, provider status and grouped controls. */
@Composable
internal fun SonoraGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    androidx.compose.foundation.layout.Box(
        modifier = modifier.sonoraGlass(shape = shape),
        content = content
    )
}
