package com.cloudmusic.md3.core.designsystem.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

@Immutable
data class MotionConfig(
    val enableBounceFeedback: Boolean = true
) {
    /** Fluid quintic-out curve: brisk launch, gracefully unhurried settle. */
    val gracefulEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

    fun duration(baseMs: Int): Int = baseMs.coerceAtLeast(80)

    fun <T> gracefulTween(baseMs: Int = 380): TweenSpec<T> =
        tween(durationMillis = duration(baseMs), easing = gracefulEasing)

    fun <T> qBouncySpring(): SpringSpec<T> =
        spring(dampingRatio = 0.72f, stiffness = 340f)

    val lensGlideSpring: SpringSpec<Dp>
        get() = qBouncySpring()

    val sheetSlideSpec: TweenSpec<IntOffset>
        get() = gracefulTween(420)

    fun detailEnterTransition(@Suppress("UNUSED_PARAMETER") preferZoom: Boolean = true): EnterTransition =
        slideInHorizontally(animationSpec = gracefulTween(400)) { it } +
            fadeIn(tween(duration(220)))

    fun detailPopExitTransition(@Suppress("UNUSED_PARAMETER") preferZoom: Boolean = true): ExitTransition =
        slideOutHorizontally(animationSpec = gracefulTween(380)) { it } +
            fadeOut(tween(duration(220)))

    fun backgroundExitTransition(@Suppress("UNUSED_PARAMETER") preferZoom: Boolean = true): ExitTransition =
        slideOutHorizontally(animationSpec = gracefulTween(400)) { -(it / 5) } +
            scaleOut(targetScale = 0.95f, animationSpec = gracefulTween(400)) +
            fadeOut(tween(duration(240)))

    fun backgroundPopEnterTransition(@Suppress("UNUSED_PARAMETER") preferZoom: Boolean = true): EnterTransition =
        slideInHorizontally(animationSpec = gracefulTween(380)) { -(it / 5) } +
            scaleIn(initialScale = 0.95f, animationSpec = gracefulTween(380)) +
            fadeIn(tween(duration(240)))
}

val LocalMotionConfig = staticCompositionLocalOf { MotionConfig() }
