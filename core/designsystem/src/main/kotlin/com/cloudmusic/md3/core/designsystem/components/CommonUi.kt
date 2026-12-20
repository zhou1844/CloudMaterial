package com.cloudmusic.md3.core.designsystem.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.Track

/** 生成指定像素的网易云 CDN 高清图链接（剥离低清缩略图参数） */
fun sizedNcmImageUrl(url: String?, sizePx: Int): String? {
    val raw = url?.takeIf { it.isNotBlank() }?.replaceFirst("http://", "https://") ?: return null
    if (!raw.contains("music.126.net")) return raw
    val base = raw.substringBefore('?')
    return "$base?param=${sizePx}y${sizePx}"
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!actionText.isNullOrBlank() && onActionClick != null) {
            Text(
                text = actionText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

/**
 * Pure Material Design 3 风格黑胶 VIP 徽章：
 * - 严格使用 MaterialTheme.colorScheme 动态主题色（primaryContainer / primary）
 * - 统一展示「黑胶VIP」与内嵌等级小胶囊（Lv.X）
 */
@Composable
fun VipBadgePill(
    text: String = "",
    vipLevel: Int = 0,
    modifier: Modifier = Modifier
) {
    val resolvedLevel = if (vipLevel > 0) {
        vipLevel
    } else {
        Regex("Lv\\.?\\s*(\\d+)", RegexOption.IGNORE_CASE)
            .find(text)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: 0
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(
                start = 6.dp,
                end = if (resolvedLevel > 0) 3.dp else 7.dp,
                top = 2.dp,
                bottom = 2.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Album,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(11.dp)
        )
        Text(
            text = "黑胶VIP",
            fontSize = 10.sp,
            lineHeight = 12.sp,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false
        )
        if (resolvedLevel > 0) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Lv.$resolvedLevel",
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun QualityBadgePill(
    text: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
            .border(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** 记录最近一次点击歌曲封面的屏幕坐标区域，供播放页从封面位置展开动效使用 */
object TrackCoverOriginRegistry {
    @Volatile
    var lastClickedCoverRect: Rect? = null
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRowItem(
    track: Track,
    index: Int? = null,
    isActive: Boolean = false,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val coverBoundsRef = remember { arrayOfNulls<Rect>(1) }
    val effectiveLongClick: () -> Unit = onLongClick ?: {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        clipboard.setText(AnnotatedString(track.name))
        DynamicIslandNotifier.post("已复制歌名", track.name, DynamicPillType.SUCCESS, durationMs = 1800L)
    }
    val isUnavailable = !track.isAvailable
    val grayFilter = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                when {
                    selectionMode && isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f)
                    isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else -> Color.Transparent
                }
            )
            .combinedClickable(
                onClick = {
                    if (!selectionMode && isUnavailable) {
                        DynamicIslandNotifier.post(
                            title = "该歌曲暂无版权",
                            subtitle = track.name,
                            type = DynamicPillType.ERROR,
                            durationMs = 2000L
                        )
                        return@combinedClickable
                    }
                    if (!selectionMode) {
                        TrackCoverOriginRegistry.lastClickedCoverRect = coverBoundsRef[0]
                    }
                    onClick()
                },
                onLongClick = effectiveLongClick
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onClick() },
                modifier = Modifier.size(32.dp)
            )
            Spacer(Modifier.width(4.dp))
        } else if (index != null) {
            Text(
                text = "${index + 1}",
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    isUnavailable -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    isActive -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.width(28.dp)
            )
        }
        val ctx = LocalContext.current
        AsyncImage(
            model = ImageRequest.Builder(ctx)
                .data(sizedNcmImageUrl(track.coverUrl, 160))
                .crossfade(true)
                .build(),
            contentDescription = track.name,
            contentScale = ContentScale.Crop,
            colorFilter = if (isUnavailable) grayFilter else null,
            modifier = Modifier
                .size(48.dp)
                .alpha(if (isUnavailable) 0.48f else 1f)
                .onGloballyPositioned { coords -> coverBoundsRef[0] = coords.boundsInRoot() }
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = when {
                        isUnavailable -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        isActive -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isUnavailable) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "无版权",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                } else if (track.isVipOnly) {
                    Spacer(Modifier.width(6.dp))
                    QualityBadgePill(text = "VIP")
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    append(track.artistText)
                    if (track.album.name.isNotBlank()) append(" · ${track.album.name}")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (isUnavailable) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!selectionMode && onMoreClick != null) {
            IconButton(onClick = onMoreClick) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "更多",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** 歌单封面卡片：仅裁剪封面图并叠加播放量角标 */
@Composable
fun PlaylistCoverCard(
    playlist: PlaylistSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(146.dp)
            .bounceClick(scaleDown = 0.96f, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            val ctx = LocalContext.current
            AsyncImage(
                model = ImageRequest.Builder(ctx)
                    .data(sizedNcmImageUrl(playlist.coverUrl, 400))
                    .crossfade(true)
                    .build(),
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            if (playlist.playCount > 0L) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.54f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = formatPlayCount(playlist.playCount),
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 19.sp,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

private fun formatPlayCount(count: Long): String = when {
    count >= 100_000_000L -> "%.1f亿".format(count / 100_000_000.0)
    count >= 10_000L -> "%.1f万".format(count / 10_000.0)
    else -> count.toString()
}

/**
 * Reusable in-playlist real-time search bar (歌单内搜索组件).
 */
@Composable
fun PlaylistLocalSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "在歌单内搜索歌曲、歌手或专辑",
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        shape = RoundedCornerShape(999.dp),
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "搜索",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清空",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        placeholder = {
            Text(
                text = placeholder,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.56f),
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            focusedBorderColor = MaterialTheme.colorScheme.primary
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/** 歌单封面左上角半透明公开/私密小图标角标 */
@Composable
fun PlaylistPrivacyBadge(
    isPrivate: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val badgeSize = if (compact) 18.dp else 24.dp
    val iconSize = if (compact) 11.dp else 14.dp
    Box(
        modifier = modifier
            .size(badgeSize)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.46f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isPrivate) Icons.Rounded.Lock else Icons.Rounded.Public,
            contentDescription = if (isPrivate) "私密歌单" else "公开歌单",
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.size(iconSize)
        )
    }
}
