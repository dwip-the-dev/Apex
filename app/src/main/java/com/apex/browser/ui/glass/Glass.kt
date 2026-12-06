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

/**
 * IMPORTANT: the [LayerBackdrop] must only ever record plain background
 * content (the wallpaper). Every surface using [apexGlass] has to live OUTSIDE
 * that recorded layer, otherwise the backdrop captures itself and the render
 * thread recurses until it stack-overflows.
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

/** Real refractive liquid glass via kyant0 Backdrop. */
fun Modifier.apexGlass(
    backdrop: Backdrop,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = Color.Unspecified,
    blurRadius: Dp = 12.dp,
    refraction: Boolean = true
): Modifier = this.drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
        vibrancy()
        blur(blurRadius.toPx())
        if (refraction) {
            lens(10.dp.toPx(), 18.dp.toPx(), chromaticAberration = true)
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
    tint: Color = Color(0x24FFFFFF),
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
