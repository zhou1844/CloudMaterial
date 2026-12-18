package com.cloudmusic.md3.core.designsystem.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.cloudmusic.md3.core.model.ChorusSegment
import kotlin.math.PI
import kotlin.math.sin

/**
 * Shared Pure MD3 customizable music progress bar supporting 3 clean styles:
 * - "CAPSULE": Thick rounded MD3 capsule bar + elastic circle thumb
 * - "MINIMAL": Ultra-clean thin line + subtle dot thumb
 * - "EQUALIZER": Vertical spectrum bar progress track
 *
 * Chorus segments are highlighted along their full duration (`startMs..endMs`).
 */
@Composable
fun Md3MusicProgressBar(
    fraction: Float,
    isPlaying: Boolean,
    styleName: String,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
    thumbColor: Color = activeColor,
    chorusColor: Color = MaterialTheme.colorScheme.primary,
    chorusSegments: List<ChorusSegment> = emptyList(),
    durationMs: Long = 0L,
    onSeekStart: (Float) -> Unit = {},
    onSeekChange: (Float) -> Unit = {},
    onSeekFinish: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(fraction) }
    val displayFraction = (if (dragging) dragValue else fraction).coerceIn(0f, 1f)

    val infiniteTransition = rememberInfiniteTransition(label = "eqPhase")
    val eqPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeekStart(f)
                    onSeekChange(f)
                    onSeekFinish(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragValue = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekStart(dragValue)
                        onSeekChange(dragValue)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragValue = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekChange(dragValue)
                    },
                    onDragEnd = {
                        dragging = false
                        onSeekFinish(dragValue)
                    },
                    onDragCancel = {
                        dragging = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            val padX = 8.dp.toPx()
            val trackW = (size.width - padX * 2f).coerceAtLeast(1f)
            val cy = size.height / 2f
            val activeEndX = padX + trackW * displayFraction

            when (styleName) {
                "MINIMAL" -> {
                    val stroke = 2.2.dp.toPx()
                    drawLine(
                        color = inactiveColor,
                        start = Offset(padX, cy),
                        end = Offset(padX + trackW, cy),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawChorusOverlay(chorusSegments, durationMs, padX, trackW, cy, chorusColor, 3.8.dp.toPx())
                    drawLine(
                        color = activeColor,
                        start = Offset(padX, cy),
                        end = Offset(activeEndX, cy),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = thumbColor,
                        radius = if (dragging) 6.5.dp.toPx() else 4.5.dp.toPx(),
                        center = Offset(activeEndX, cy)
                    )
                }

                "EQUALIZER" -> {
                    val barCount = 44
                    val spacing = trackW / barCount
                    val barW = (spacing * 0.52f).coerceAtLeast(2.dp.toPx())
                    val maxH = 18.dp.toPx()
                    val minH = 4.dp.toPx()
                    for (i in 0 until barCount) {
                        val barFraction = i.toFloat() / (barCount - 1).coerceAtLeast(1)
                        val bx = padX + i * spacing + spacing / 2f
                        val isPast = barFraction <= displayFraction
                        val baseShape = 0.35f + 0.65f * kotlin.math.abs(sin(i * 0.58f + 0.7f))
                        val liveBoost = if (isPast && isPlaying) {
                            0.18f * sin(eqPhase * 1.4f + i * 0.7f)
                        } else 0f
                        val h = minH + (maxH - minH) * (baseShape + liveBoost).coerceIn(0.15f, 1f)
                        val inChorus = durationMs > 0L && chorusSegments.any { seg ->
                            val t = (barFraction * durationMs).toLong()
                            t in seg.startMs..seg.endMs
                        }
                        val color = when {
                            isPast -> activeColor
                            inChorus -> chorusColor.copy(alpha = 0.78f)
                            else -> inactiveColor
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(bx - barW / 2f, cy - h / 2f),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }

                else -> {
                    // CAPSULE (MD3 classic thick rounded bar)
                    val trackH = if (dragging) 8.dp.toPx() else 6.dp.toPx()
                    drawRoundRect(
                        color = inactiveColor,
                        topLeft = Offset(padX, cy - trackH / 2f),
                        size = Size(trackW, trackH),
                        cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                    )
                    drawChorusOverlay(chorusSegments, durationMs, padX, trackW, cy, chorusColor, trackH)
                    val activeW = (activeEndX - padX).coerceAtLeast(0f)
                    if (activeW > 0f) {
                        drawRoundRect(
                            color = activeColor,
                            topLeft = Offset(padX, cy - trackH / 2f),
                            size = Size(activeW, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                    }
                    drawCircle(
                        color = thumbColor,
                        radius = if (dragging) 9.dp.toPx() else 7.dp.toPx(),
                        center = Offset(activeEndX, cy)
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawChorusOverlay(
    chorusSegments: List<ChorusSegment>,
    durationMs: Long,
    padX: Float,
    trackW: Float,
    cy: Float,
    chorusColor: Color,
    strokePx: Float
) {
    if (chorusSegments.isEmpty() || durationMs <= 0L) return
    val safeDur = durationMs.coerceAtLeast(1L)
    chorusSegments.forEach { seg ->
        val sx = padX + (seg.startMs.toFloat() / safeDur).coerceIn(0f, 1f) * trackW
        val ex = padX + (seg.endMs.toFloat() / safeDur).coerceIn(0f, 1f) * trackW
        if (ex > sx) {
            drawLine(
                color = chorusColor.copy(alpha = 0.85f),
                start = Offset(sx, cy),
                end = Offset(ex, cy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
    }
}
