package com.cloudmusic.md3.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest

enum class DynamicPillType {
    DOWNLOAD_START,
    UPLOAD_START,
    SUCCESS,
    ERROR
}

data class DynamicPillEvent(
    val id: Long = System.nanoTime(),
    val title: String,
    val subtitle: String? = null,
    val type: DynamicPillType = DynamicPillType.SUCCESS,
    val durationMs: Long = 2600L
)

/**
 * Process-wide lightweight publisher for Dynamic-Island-style top pill notifications.
 */
object DynamicIslandNotifier {
    private val _events = MutableSharedFlow<DynamicPillEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    fun post(
        title: String,
        subtitle: String? = null,
        type: DynamicPillType = DynamicPillType.SUCCESS,
        durationMs: Long = 2600L
    ) {
        _events.tryEmit(
            DynamicPillEvent(
                title = title,
                subtitle = subtitle,
                type = type,
                durationMs = durationMs
            )
        )
    }
}

/**
 * Dynamic-Island-style top drop-down pill overlay rendered at root level above all screens.
 */
@Composable
fun TopDynamicPillHost(
    modifier: Modifier = Modifier
) {
    var activeEvent by remember { mutableStateOf<DynamicPillEvent?>(null) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        DynamicIslandNotifier.events.collectLatest { event ->
            activeEvent = event
            visible = true
            delay(event.durationMs)
            visible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 8.dp, start = 20.dp, end = 20.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = visible && activeEvent != null,
            enter = slideInVertically(
                animationSpec = spring(
                    dampingRatio = 0.66f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                initialOffsetY = { -it * 2 }
            ) + scaleIn(
                initialScale = 0.84f,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)
            ) + fadeIn(tween(180)),
            exit = slideOutVertically(
                animationSpec = tween(220),
                targetOffsetY = { -it * 2 }
            ) + scaleOut(
                targetScale = 0.88f,
                animationSpec = tween(200)
            ) + fadeOut(tween(180))
        ) {
            val event = activeEvent ?: return@AnimatedVisibility
            val badgeBg = when (event.type) {
                DynamicPillType.DOWNLOAD_START, DynamicPillType.UPLOAD_START -> MaterialTheme.colorScheme.primaryContainer
                DynamicPillType.SUCCESS -> Color(0xFF2E7D32)
                DynamicPillType.ERROR -> MaterialTheme.colorScheme.errorContainer
            }
            val badgeTint = when (event.type) {
                DynamicPillType.DOWNLOAD_START, DynamicPillType.UPLOAD_START -> MaterialTheme.colorScheme.onPrimaryContainer
                DynamicPillType.SUCCESS -> Color.White
                DynamicPillType.ERROR -> MaterialTheme.colorScheme.onErrorContainer
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 6.dp,
                shadowElevation = 10.dp,
                modifier = Modifier.widthIn(min = 180.dp, max = 330.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(badgeBg),
                        contentAlignment = Alignment.Center
                    ) {
                        when (event.type) {
                            DynamicPillType.DOWNLOAD_START -> Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = badgeTint,
                                modifier = Modifier.size(17.dp)
                            )
                            DynamicPillType.UPLOAD_START -> CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = badgeTint
                            )
                            DynamicPillType.SUCCESS -> Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = badgeTint,
                                modifier = Modifier.size(17.dp)
                            )
                            DynamicPillType.ERROR -> Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = badgeTint,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Text(
                            text = event.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!event.subtitle.isNullOrBlank()) {
                            Text(
                                text = event.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
