package com.cloudmusic.md3.core.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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

/** 无边框 MD3 悬浮容器（用于底栏与迷你歌栏） */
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

/** 无边框 MD3 吨位填充卡片 */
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

/** 基于 graphicsLayer 的弹性按压缩放修饰符 */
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

/** 播放页沉浸式主题色渐变背景（切歌时平滑过渡，避免生硬突变） */
@Composable
fun AmbientCoverBackground(
    primaryGlow: Color,
    secondaryGlow: Color,
    deepBackdrop: Color,
    modifier: Modifier = Modifier
) {
    val animSpec = tween<Color>(durationMillis = 750, easing = FastOutSlowInEasing)
    val animatedPrimary by animateColorAsState(primaryGlow, animationSpec = animSpec, label = "ambientPrimary")
    val animatedSecondary by animateColorAsState(secondaryGlow, animationSpec = animSpec, label = "ambientSecondary")
    val animatedBackdrop by animateColorAsState(deepBackdrop, animationSpec = animSpec, label = "ambientBackdrop")

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    animatedPrimary.copy(alpha = 0.28f),
                    animatedSecondary.copy(alpha = 0.14f),
                    animatedBackdrop
                )
            )
        )
    )
}
