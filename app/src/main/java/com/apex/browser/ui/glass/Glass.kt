package com.apex.browser.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop

/**
 * The third-party backdrop effect recursively captures the render tree on
 * some devices (stack overflow in RenderThread), so the glass look here is
 * created with plain, safe Compose modifiers instead: translucent tint, a
 * hairline highlight border and a soft shadow.
 */
object ApexGlassBackdrop : Backdrop {
    override val isCoordinatesDependent: Boolean = false

    override fun DrawScope.drawBackdrop(
        density: androidx.compose.ui.unit.Density,
        coordinates: androidx.compose.ui.layout.LayoutCoordinates?,
        layerBlock: (androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit)?
    ) = Unit
}

@Composable
fun rememberApexBackdrop(): Backdrop = ApexGlassBackdrop

val LocalApexBackdrop = compositionLocalOf<Backdrop?> { null }

@Composable
fun ProvideApexBackdrop(backdrop: Backdrop, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalApexBackdrop provides backdrop, content = content)
}

@Composable
fun apexBackdrop(): Backdrop = LocalApexBackdrop.current ?: ApexGlassBackdrop

fun Modifier.apexGlass(
    backdrop: Backdrop,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = Color.Unspecified,
    blurRadius: Dp = 14.dp,
    refraction: Boolean = true
): Modifier = this
    .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f))
    .background(if (tint != Color.Unspecified) tint else Color(0x20FFFFFF), shape)
    .border(1.dp, Color(0x30FFFFFF), shape)

@Composable
fun GlassIconButton(
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color(0x20FFFFFF),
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
