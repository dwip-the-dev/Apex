package com.apex.browser.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow

/**
 * Only the wallpaper (and, when supported, the webpage) may be recorded into
 * this layer. Glass surfaces must stay outside it or the backdrop samples
 * itself and the render thread stack-overflows.
 */
@Composable
fun rememberApexBackdrop(): LayerBackdrop = rememberLayerBackdrop()

val LocalApexBackdrop = compositionLocalOf<Backdrop?> { null }

@Composable
fun ProvideApexBackdrop(backdrop: Backdrop, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalApexBackdrop provides backdrop, content = content)
}

@Composable
fun apexBackdrop(): Backdrop = LocalApexBackdrop.current ?: rememberApexBackdrop()

/** Frosted, refractive liquid glass with edge highlight and depth shadow. */
fun Modifier.apexGlass(
    backdrop: Backdrop,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = Color.Unspecified,
    blurRadius: Dp = 18.dp,
    refraction: Boolean = true
): Modifier = this.drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    highlight = { Highlight.Default.copy(width = 1.1.dp, alpha = 1f) },
    shadow = {
        Shadow(
            radius = 26.dp,
            color = Color.Black.copy(alpha = 0.42f)
        )
    },
    innerShadow = {
        InnerShadow(
            radius = 10.dp,
            color = Color.White.copy(alpha = 0.14f)
        )
    },
    effects = {
        vibrancy()
        blur(blurRadius.toPx())
        if (refraction) {
            // Strong edge refraction with a subtle dispersion rim.
            lens(
                refractionHeight = 16.dp.toPx(),
                refractionAmount = 30.dp.toPx(),
                depthEffect = true,
                chromaticAberration = true
            )
        }
    },
    onDrawSurface = {
        if (tint.isSpecified) {
            drawRect(tint)
        }
    }
)

@Composable
fun GlassIconButton(
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color(0x38FFFFFF),
    shape: Shape = CircleShape,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "glass-press"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .apexGlass(backdrop = backdrop, shape = shape, tint = tint)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
