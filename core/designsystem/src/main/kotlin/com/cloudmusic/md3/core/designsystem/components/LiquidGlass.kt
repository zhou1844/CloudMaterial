package com.cloudmusic.md3.core.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudmusic.md3.core.designsystem.motion.LocalMotionConfig

/**
 * Authentic borderless Google Material Design 3 Elevated Tonal Surface
 * (used for floating navigation pill and mini player bar — zero harsh borders!).
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(999.dp),
    elevation: Dp = 6.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 6.dp,
        shadowElevation = elevation
    ) {
        Box(content = content)
    }
}

/**
 * Authentic borderless Google Material Design 3 Filled Tonal Card.
 * Relies purely on MD3 Tonal Surface Elevation (surfaceContainer / primaryContainer) with zero harsh outlines.
 */
@Composable
fun FrostedCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    accentTint: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val containerColor = if (accentTint != null) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor),
        content = content
    )
}

/**
 * GPU-only (graphicsLayer) Q-bouncy spring press animation: zero relayout cost, silky 120fps.
 */
fun Modifier.bounceClick(
    scaleDown: Float = 0.94f,
    onClick: () -> Unit
): Modifier = composed {
    val motion = LocalMotionConfig.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val target = if (pressed && motion.enableBounceFeedback) scaleDown else 1f
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = motion.qBouncySpring(),
        label = "bounceScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * Subtle Material You tonal backdrop gradient for the immersive full-screen player.
 */
@Composable
fun AmbientCoverBackground(
    primaryGlow: Color,
    secondaryGlow: Color,
    deepBackdrop: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    primaryGlow.copy(alpha = 0.28f),
                    secondaryGlow.copy(alpha = 0.14f),
                    deepBackdrop
                )
            )
        )
    )
}
