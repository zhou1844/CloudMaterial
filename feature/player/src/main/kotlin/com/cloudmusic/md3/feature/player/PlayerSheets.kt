package com.cloudmusic.md3.feature.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.designsystem.components.TrackRowItem
import com.cloudmusic.md3.core.designsystem.components.VipBadgePill
import com.cloudmusic.md3.core.model.AudioEffectConfig
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.CommentItem
import com.cloudmusic.md3.core.model.CommentSortType
import com.cloudmusic.md3.core.model.EqPreset
import com.cloudmusic.md3.core.model.Track

/** 音质选择弹窗（纯正 MD3 胶囊网格风格，复用于播放音质与长按下载选音质） */
@Composable
internal fun QualitySelectorSheet(
    selected: AudioQuality,
    onSelect: (AudioQuality) -> Unit,
    title: String = "选择播放音质",
    subtitle: String = "切换后在当前进度无缝生效"
) {
    val entries = remember { AudioQuality.entries.reversed() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(2.dp))
        entries.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { quality ->
                    val isSelected = quality == selected
                    val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                    val fg = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(bg)
                            .clickable { onSelect(quality) }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = quality.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "已选",
                                tint = fg,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text(
                                text = quality.shortBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (rowItems.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** 评论区内容面板（原生 120Hz 丝滑滑动 + 长按复制 + 点击直呼键盘回复 + 页内展开二级回复） */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommentsSheetContent(
    state: CommentSheetState,
    onClose: () -> Unit,
    onSortChange: (CommentSortType) -> Unit,
    onLoadMore: () -> Unit,
    onLikeComment: (CommentItem) -> Unit,
    onReplyClick: (CommentItem, Long) -> Unit,
    onClearReply: () -> Unit,
    onToggleInlineReplies: (CommentItem) -> Unit,
    onLoadMoreInlineReplies: (Long) -> Unit,
    onLikeInlineReply: (Long, CommentItem) -> Unit,
    onSaveScrollPosition: (Int, Int) -> Unit,
    onOpenAuthorProfile: (Long) -> Unit,
    onSubmit: (String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var focusTick by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    fun copyCommentText(content: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("comment", content))
        DynamicIslandNotifier.post("已复制评论内容", type = DynamicPillType.SUCCESS, durationMs = 1600L)
    }

    fun triggerReplyAndShowKeyboard(target: CommentItem, parentId: Long) {
        onReplyClick(target, parentId)
        focusTick += 1
    }

    LaunchedEffect(focusTick) {
        if (focusTick > 0) {
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = state.savedScrollIndex,
        initialFirstVisibleItemScrollOffset = state.savedScrollOffset
    )

    val shouldLoadMore by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 5
        }
    }

    LaunchedEffect(shouldLoadMore, state.hasMore, state.isLoadingMore) {
        if (shouldLoadMore && state.hasMore && !state.isLoadingMore && !state.isLoading) {
            onLoadMore()
        }
    }

    fun openAuthor(uid: Long) {
        onSaveScrollPosition(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        onOpenAuthorProfile(uid)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.88f)
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "评论(${state.totalCount})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CommentSortType.entries.forEach { sort ->
                    val active = state.sortType == sort
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSortChange(sort) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = sort.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (active) {
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(2.5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭评论区", modifier = Modifier.size(20.dp))
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

        if (state.isLoading) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(
                    items = state.comments,
                    key = { it.commentId },
                    contentType = { "comment_item" }
                ) { item ->
                    val inlineState = state.inlineReplies[item.commentId]
                    val isExpanded = inlineState?.isExpanded == true
                    val isLocatedParent = state.locatedParentCommentId > 0L && item.commentId == state.locatedParentCommentId

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .then(
                                if (isLocatedParent) {
                                    Modifier
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                } else Modifier
                            )
                            .combinedClickable(
                                onClick = { triggerReplyAndShowKeyboard(item, item.commentId) },
                                onLongClick = { copyCommentText(item.content) }
                            )
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = item.author.avatarUrl,
                                contentDescription = item.author.nickname,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { openAuthor(item.author.userId) }
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { openAuthor(item.author.userId) }
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.author.nickname,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (item.author.isVip) {
                                        Spacer(Modifier.width(6.dp))
                                        VipBadgePill(vipLevel = item.author.vipLevel)
                                    }
                                }
                                Text(
                                    text = buildString {
                                        append(item.timeDisplay)
                                        if (!item.ipLocation.isNullOrBlank()) append(" ${item.ipLocation}")
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onLikeComment(item) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                if (item.likedCount > 0) {
                                    Text(
                                        text = "${item.likedCount}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (item.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Icon(
                                    imageVector = if (item.liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                    contentDescription = "点赞",
                                    tint = if (item.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = item.content,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 23.sp,
                            modifier = Modifier.padding(start = 46.dp)
                        )

                        // 页内直接展开二级回复（含展开/收起按钮与加载更多）
                        if (item.replyCount > 0 || (inlineState != null && inlineState.replies.isNotEmpty())) {
                            if (!isExpanded) {
                                Text(
                                    text = "── 展开 ${maxOf(item.replyCount, inlineState?.replies?.size ?: 0)} 条回复 ⌄",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(start = 46.dp, top = 6.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onToggleInlineReplies(item) }
                                        .padding(vertical = 4.dp, horizontal = 4.dp)
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .padding(start = 46.dp, top = 8.dp)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (inlineState?.isLoading == true) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Text(
                                                text = "正在加载回复...",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        inlineState?.replies.orEmpty().forEach { reply ->
                                            val isLocatedReply = state.locatedTargetCommentId > 0L &&
                                                reply.commentId == state.locatedTargetCommentId
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .then(
                                                        if (isLocatedReply) {
                                                            Modifier
                                                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                                        } else Modifier
                                                    )
                                                    .combinedClickable(
                                                        onClick = { triggerReplyAndShowKeyboard(reply, item.commentId) },
                                                        onLongClick = { copyCommentText(reply.content) }
                                                    )
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    AsyncImage(
                                                        model = reply.author.avatarUrl,
                                                        contentDescription = reply.author.nickname,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(26.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                                            .clickable { openAuthor(reply.author.userId) }
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Column(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clickable { openAuthor(reply.author.userId) }
                                                    ) {
                                                        Text(
                                                            text = reply.author.nickname,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = buildString {
                                                                append(reply.timeDisplay)
                                                                if (!reply.ipLocation.isNullOrBlank()) append(" ${reply.ipLocation}")
                                                            },
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .clickable { onLikeInlineReply(item.commentId, reply) }
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        if (reply.likedCount > 0) {
                                                            Text(
                                                                text = "${reply.likedCount}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = if (reply.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                            Spacer(Modifier.width(3.dp))
                                                        }
                                                        Icon(
                                                            imageVector = if (reply.liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                                            contentDescription = "点赞回复",
                                                            tint = if (reply.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.height(4.dp))
                                                val showRepliedTarget = reply.repliedTo != null && (
                                                    (reply.repliedCommentId != null && reply.repliedCommentId != item.commentId) ||
                                                        (reply.repliedCommentId == null && reply.repliedTo!!.userId != item.author.userId)
                                                    )
                                                val primaryColor = MaterialTheme.colorScheme.primary
                                                val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                val bodyColor = MaterialTheme.colorScheme.onSurface
                                                val annotatedReply = remember(reply.commentId, reply.content, reply.repliedTo, showRepliedTarget, primaryColor, mutedColor, bodyColor) {
                                                    buildAnnotatedString {
                                                        if (showRepliedTarget) {
                                                            withStyle(SpanStyle(color = mutedColor, fontWeight = FontWeight.Bold)) {
                                                                append("回复 ")
                                                            }
                                                            withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold)) {
                                                                append("@${reply.repliedTo!!.nickname}")
                                                            }
                                                            withStyle(SpanStyle(color = mutedColor, fontWeight = FontWeight.Bold)) {
                                                                append("：")
                                                            }
                                                        }
                                                        withStyle(SpanStyle(color = bodyColor)) {
                                                            append(reply.content)
                                                        }
                                                    }
                                                }
                                                Text(
                                                    text = annotatedReply,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    lineHeight = 20.sp,
                                                    modifier = Modifier.padding(start = 34.dp)
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 34.dp),
                                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (inlineState?.isLoadingMore == true) {
                                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                            } else if (inlineState?.hasMore == true) {
                                                Text(
                                                    text = "展开更多回复 ⌄",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable { onLoadMoreInlineReplies(item.commentId) }
                                                        .padding(vertical = 2.dp, horizontal = 4.dp)
                                                )
                                            }
                                            Text(
                                                text = "收起回复 ⌃",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { onToggleInlineReplies(item) }
                                                    .padding(vertical = 2.dp, horizontal = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                        modifier = Modifier.padding(start = 46.dp, top = 12.dp)
                    )
                }

                if (state.isLoadingMore) {
                    item(key = "loading_more") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                    }
                } else if (state.hasMore && state.comments.isNotEmpty()) {
                    item(key = "load_more_btn") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            OutlinedButton(onClick = onLoadMore) {
                                Text("加载更多评论")
                            }
                        }
                    }
                } else if (!state.hasMore && state.comments.isNotEmpty()) {
                    item(key = "all_loaded") {
                        Text(
                            text = "已加载全部评论",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            }
        }

        // Pure MD3 底部评论与回复输入区
        val canSend = draft.isNotBlank() && !state.isPosting
        fun performSubmit() {
            if (!canSend) return
            val text = draft
            draft = ""
            keyboardController?.hide()
            onSubmit(text)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = state.replyTarget != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val target = state.replyTarget
                if (target != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "回复 @${target.author.nickname}：${target.content}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onClearReply,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "取消回复",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(26.dp)
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                text = if (state.replyTarget != null) {
                                    "回复 @${state.replyTarget.author.nickname}..."
                                } else {
                                    "听了这么多，写下此刻的心情..."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { performSubmit() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                        )
                    }
                }

                FilledIconButton(
                    enabled = canSend,
                    onClick = { performSubmit() },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.size(46.dp)
                ) {
                    if (state.isPosting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "发送评论",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FloorRepliesSheetContent(
    state: FloorRepliesState,
    onBack: () -> Unit,
    onCloseAll: () -> Unit,
    onLoadMore: () -> Unit,
    onLikeReply: (CommentItem) -> Unit,
    onOpenAuthorProfile: (Long) -> Unit,
    onSubmitReply: (String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 4
        }
    }
    LaunchedEffect(shouldLoadMore, state.hasMore, state.isLoadingMore) {
        if (shouldLoadMore && state.hasMore && !state.isLoadingMore && !state.isLoading) {
            onLoadMore()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.90f)
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回评论列表")
            }
            Text(
                text = "回复 (${state.totalCount})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onCloseAll) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

        if (state.isLoading) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                state.parentComment?.let { parent ->
                    item(key = "parent_${parent.commentId}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(
                                    model = parent.author.avatarUrl,
                                    contentDescription = parent.author.nickname,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .clickable { onOpenAuthorProfile(parent.author.userId) }
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(parent.author.nickname, style = MaterialTheme.typography.titleSmall)
                                    Text(parent.timeDisplay, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(parent.content, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                items(state.replies, key = { "rep_${it.commentId}" }) { rep ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = rep.author.avatarUrl,
                                contentDescription = rep.author.nickname,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable { onOpenAuthorProfile(rep.author.userId) }
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rep.author.nickname, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    buildString {
                                        append(rep.timeDisplay)
                                        if (!rep.ipLocation.isNullOrBlank()) append(" ${rep.ipLocation}")
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onLikeReply(rep) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                if (rep.likedCount > 0) {
                                    Text(
                                        text = "${rep.likedCount}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (rep.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Icon(
                                    imageVector = if (rep.liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                    contentDescription = "点赞回复",
                                    tint = if (rep.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = rep.content,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 42.dp)
                        )
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                        modifier = Modifier.padding(start = 42.dp, top = 10.dp)
                    )
                }

                if (state.isLoadingMore) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(14.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("回复楼主...") },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.weight(1f)
            )
            IconButton(
                enabled = draft.isNotBlank(),
                onClick = {
                    val t = draft
                    draft = ""
                    onSubmitReply(t)
                }
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送回复")
            }
        }
    }
}

/** 播放页二级菜单（纯正 MD3 胶囊网格风格，宽松透气） */
@Composable
internal fun SecondaryMenuSheetContent(
    track: Track?,
    currentQualityLabel: String = "",
    isInTogetherRoom: Boolean = false,
    playbackSpeed: Float = 1.0f,
    sleepTimerRemainingMs: Long? = null,
    sleepTimerStopAfterTrack: Boolean = false,
    desktopLyricsEnabled: Boolean = false,
    desktopLyricsLocked: Boolean = false,
    onOpenArtist: (Long) -> Unit,
    onOpenArtistPicker: () -> Unit,
    onOpenAlbum: (Long) -> Unit = {},
    onOpenSleepTimer: () -> Unit = {},
    onOpenSpeed: () -> Unit = {},
    onToggleDesktopLyrics: () -> Unit = {},
    onOpenQuality: () -> Unit = {},
    onOpenListenTogether: () -> Unit = {},
    onShareTrack: () -> Unit = {},
    onDownloadCover: () -> Unit,
    onOpenEq: () -> Unit,
    onDownloadTrack: () -> Unit
) {
    val validArtists = track?.artists?.filter { it.id > 0L }.orEmpty()
    val albumId = track?.album?.id ?: 0L
    val albumName = track?.album?.name.orEmpty()
    val sleepActive = sleepTimerStopAfterTrack || (sleepTimerRemainingMs != null && sleepTimerRemainingMs > 0L)
    val sleepLabel = when {
        sleepTimerStopAfterTrack -> "播完本曲停"
        sleepTimerRemainingMs != null && sleepTimerRemainingMs > 0L -> {
            val sec = sleepTimerRemainingMs / 1000L
            "定时 · %02d:%02d".format(sec / 60, sec % 60)
        }
        else -> "定时关闭"
    }
    val speedActive = kotlin.math.abs(playbackSpeed - 1.0f) > 0.01f
    val speedLabel = if (speedActive) "倍速 · ${"%.2f".format(playbackSpeed).trimEnd('0').trimEnd('.')}x" else "倍速播放"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
            Text(
                text = track?.name ?: "更多操作",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!track?.artistText.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track!!.artistText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(2.dp))

        // 第 1 行：一起听 | 分享歌曲
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Md3MenuCapsule(
                icon = Icons.Rounded.People,
                label = if (isInTogetherRoom) "一起听中" else "一起听",
                highlighted = isInTogetherRoom,
                onClick = onOpenListenTogether,
                modifier = Modifier.weight(1f)
            )
            Md3MenuCapsule(
                icon = Icons.Rounded.Share,
                label = "分享歌曲",
                onClick = onShareTrack,
                modifier = Modifier.weight(1f)
            )
        }

        // 第 2 行：切换音质 | 查看歌手
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Md3MenuCapsule(
                icon = Icons.Rounded.HighQuality,
                label = if (currentQualityLabel.isNotBlank()) "音质 · $currentQualityLabel" else "切换音质",
                onClick = onOpenQuality,
                modifier = Modifier.weight(1f)
            )
            Md3MenuCapsule(
                icon = Icons.Rounded.Person,
                label = when {
                    validArtists.isEmpty() -> "歌手主页"
                    validArtists.size == 1 -> "歌手主页"
                    else -> "查看歌手 (${validArtists.size})"
                },
                onClick = {
                    if (validArtists.size == 1) onOpenArtist(validArtists.first().id)
                    else if (validArtists.size > 1) onOpenArtistPicker()
                },
                modifier = Modifier.weight(1f)
            )
        }

        // 第 3 行：所在专辑 | 定时关闭
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Md3MenuCapsule(
                icon = Icons.Rounded.Album,
                label = if (albumId > 0L && albumName.isNotBlank()) "专辑 · $albumName" else "所在专辑",
                onClick = { if (albumId > 0L) onOpenAlbum(albumId) },
                modifier = Modifier.weight(1f)
            )
            Md3MenuCapsule(
                icon = Icons.Rounded.Timer,
                label = sleepLabel,
                highlighted = sleepActive,
                onClick = onOpenSleepTimer,
                modifier = Modifier.weight(1f)
            )
        }

        // 第 4 行：倍速播放 | 音效均衡器
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Md3MenuCapsule(
                icon = Icons.Rounded.Speed,
                label = speedLabel,
                highlighted = speedActive,
                onClick = onOpenSpeed,
                modifier = Modifier.weight(1f)
            )
            Md3MenuCapsule(
                icon = Icons.Rounded.Equalizer,
                label = "音效均衡器",
                onClick = onOpenEq,
                modifier = Modifier.weight(1f)
            )
        }

        // 第 5 行：下载歌曲 | 保存高清封面
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Md3MenuCapsule(
                icon = Icons.Rounded.Download,
                label = "下载歌曲",
                onClick = onDownloadTrack,
                modifier = Modifier.weight(1f)
            )
            Md3MenuCapsule(
                icon = Icons.Rounded.Image,
                label = "保存高清封面",
                onClick = onDownloadCover,
                modifier = Modifier.weight(1f)
            )
        }

        // 第 6 行：悬浮窗桌面歌词（MD3 胶囊全宽入口）
        Md3MenuCapsule(
            icon = Icons.Rounded.Subtitles,
            label = when {
                desktopLyricsEnabled && desktopLyricsLocked -> "桌面歌词 · 已锁定（点此解锁）"
                desktopLyricsEnabled -> "桌面歌词 · 已开启"
                else -> "开启悬浮窗桌面歌词"
            },
            highlighted = desktopLyricsEnabled,
            onClick = onToggleDesktopLyrics,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** 定时关闭面板（纯正 MD3 胶囊风格） */
@Composable
internal fun SleepTimerSheetContent(
    remainingMs: Long?,
    stopAfterTrack: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onSelectAfterTrack: () -> Unit,
    onCancel: () -> Unit
) {
    val isActive = stopAfterTrack || (remainingMs != null && remainingMs > 0L)
    val statusText = when {
        stopAfterTrack -> "当前设置：播完本首歌曲后自动暂停"
        remainingMs != null && remainingMs > 0L -> {
            val sec = remainingMs / 1000L
            "剩余时间：%02d:%02d".format(sec / 60, sec % 60)
        }
        else -> "未开启定时关闭"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
            Text("定时关闭", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val presets = listOf(10, 15, 30, 45, 60, 90)
        presets.chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { min ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { onSelectMinutes(min) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${min} 分钟",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Md3MenuCapsule(
                icon = Icons.Rounded.Check,
                label = "播完当前歌曲",
                highlighted = stopAfterTrack,
                onClick = onSelectAfterTrack,
                modifier = Modifier.weight(1f)
            )
            Md3MenuCapsule(
                icon = Icons.Rounded.Close,
                label = "关闭定时",
                onClick = onCancel,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** 倍速播放面板（纯正 MD3 胶囊风格 + 精细滑动条） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackSpeedSheetContent(
    currentSpeed: Float,
    onSetSpeed: (Float) -> Unit
) {
    val presets = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("倍速播放", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = "${"%.2f".format(currentSpeed)}x",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = currentSpeed,
            onValueChange = { onSetSpeed(it) },
            valueRange = 0.5f..2.0f,
            steps = 29,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            presets.forEach { spd ->
                val selected = kotlin.math.abs(currentSpeed - spd) < 0.02f
                Box(
                    modifier = Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        .clickable { onSetSpeed(spd) }
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${"%.2f".format(spd).trimEnd('0').trimEnd('.')}x",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun Md3MenuCapsule(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (highlighted) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (highlighted) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 媒体音量调节面板（直接联动系统 AudioManager 媒体音量） */
@Composable
internal fun VolumeControlSheetContent() {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    var currentVol by remember {
        mutableStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat())
    }
    var lastNonZeroVol by remember {
        mutableStateOf(currentVol.takeIf { it > 0f } ?: (maxVolume * 0.5f))
    }
    val percent = ((currentVol / maxVolume) * 100f).toInt().coerceIn(0, 100)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "媒体音量",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(
                onClick = {
                    val target = if (currentVol > 0f) {
                        lastNonZeroVol = currentVol
                        0
                    } else {
                        lastNonZeroVol.toInt().coerceAtLeast(1)
                    }
                    currentVol = target.toFloat()
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                }
            ) {
                Icon(
                    imageVector = when {
                        percent == 0 -> Icons.Rounded.VolumeOff
                        percent < 45 -> Icons.Rounded.VolumeDown
                        else -> Icons.Rounded.VolumeUp
                    },
                    contentDescription = "静音/恢复音量",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = currentVol,
                onValueChange = { v ->
                    currentVol = v
                    val idx = v.toInt().coerceIn(0, maxVolume)
                    if (idx > 0) lastNonZeroVol = idx.toFloat()
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
                },
                valueRange = 0f..maxVolume.toFloat(),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AudioEffectsSheetContent(
    config: AudioEffectConfig,
    customPresets: List<EqPreset>,
    onApplyPreset: (EqPreset) -> Unit,
    onUpdateConfig: (AudioEffectConfig) -> Unit,
    onSaveCustomPreset: (String) -> Unit
) {
    val allPresets = remember(customPresets) { EqPreset.BUILT_IN_PRESETS + customPresets }
    var customName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("音效与 10 段均衡器", style = MaterialTheme.typography.titleLarge)
            Switch(
                checked = config.enabled,
                onCheckedChange = { onUpdateConfig(config.copy(enabled = it)) }
            )
        }

        Spacer(Modifier.height(14.dp))
        Text("预设音效", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            allPresets.forEach { preset ->
                FilterChip(
                    selected = config.activePresetId == preset.id,
                    onClick = { onApplyPreset(preset) },
                    label = { Text(preset.name) }
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("重低音增强 (${(config.bassBoostLevel * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge)
        Slider(
            value = config.bassBoostLevel,
            onValueChange = { onUpdateConfig(config.copy(enabled = true, activePresetId = "custom", bassBoostLevel = it)) },
            valueRange = 0f..1f
        )

        Text("3D 环绕声场 (${(config.virtualizerLevel * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge)
        Slider(
            value = config.virtualizerLevel,
            onValueChange = { onUpdateConfig(config.copy(enabled = true, activePresetId = "custom", virtualizerLevel = it)) },
            valueRange = 0f..1f
        )

        Spacer(Modifier.height(10.dp))
        Text("10 段频点增益 (-12dB ~ +12dB)", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))

        EqPreset.BAND_FREQUENCIES_HZ.forEachIndexed { idx, freqHz ->
            val gain = config.bandGainsDb.getOrElse(idx) { 0f }
            val label = if (freqHz >= 1000) "${freqHz / 1000}kHz" else "${freqHz}Hz"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(50.dp))
                Slider(
                    value = gain,
                    onValueChange = { newGain ->
                        val updated = config.bandGainsDb.toMutableList().apply {
                            while (size < 10) add(0f)
                            this[idx] = newGain
                        }
                        onUpdateConfig(
                            config.copy(
                                enabled = true,
                                activePresetId = "custom",
                                bandGainsDb = updated
                            )
                        )
                    },
                    valueRange = -12f..12f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "%+.1f".format(gain),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(42.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it },
                placeholder = { Text("命名并保存当前自定义音效") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = customName.isNotBlank(),
                onClick = {
                    onSaveCustomPreset(customName)
                    customName = ""
                }
            ) {
                Text("保存")
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { onApplyPreset(EqPreset.BUILT_IN_PRESETS.first()) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("重置为纯净原声")
        }
    }
}

/** 多歌手选择弹窗（纯正 MD3 胶囊风格，与二级菜单视觉统一） */
@Composable
internal fun ArtistPickerSheetContent(
    artists: List<com.cloudmusic.md3.core.model.ArtistRef>,
    resolvedAvatars: Map<Long, String> = emptyMap(),
    onSelectArtist: (Long) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "选择要查看的歌手",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
        )
        artists.forEach { artist ->
            val avatar = artist.avatarUrl?.takeIf { it.isNotBlank() } ?: resolvedAvatars[artist.id]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { onSelectArtist(artist.id) }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!avatar.isNullOrBlank()) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun QueueSheetContent(
    queue: List<Track>,
    currentIndex: Int,
    onSelectIndex: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.70f)
            .padding(horizontal = 12.dp)
            .padding(bottom = 24.dp)
    ) {
        Text(
            text = "当前播放队列 (${queue.size})",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
        LazyColumn(modifier = Modifier.weight(1f)) {
            itemsIndexed(queue, key = { idx, t -> "${idx}_${t.id}" }) { idx, track ->
                TrackRowItem(
                    track = track,
                    index = idx,
                    isActive = idx == currentIndex,
                    onClick = { onSelectIndex(idx) }
                )
            }
        }
    }
}

/** 长按红心弹出：添加当前歌曲到自建歌单 */
@Composable
internal fun AddToPlaylistSheetContent(
    playlists: List<com.cloudmusic.md3.core.model.PlaylistSummary>,
    onCreateNewPlaylist: () -> Unit = {},
    onSelectPlaylist: (com.cloudmusic.md3.core.model.PlaylistSummary) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.66f)
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
    ) {
        Text(
            text = "添加到歌单",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        )
        // 新建歌单胶囊入口
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .clickable(onClick = onCreateNewPlaylist)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "新建歌单",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "新建歌单并收藏",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(Modifier.height(10.dp))
        if (playlists.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂无可用的自建歌单（请先登录并同步账户）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                itemsIndexed(playlists, key = { _, p -> p.id }) { _, playlist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { onSelectPlaylist(playlist) }
                            .padding(start = 10.dp, end = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = com.cloudmusic.md3.core.designsystem.components.sizedNcmImageUrl(playlist.coverUrl, 160),
                            contentDescription = playlist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${playlist.trackCount} 首",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** 网易云官方「一起听」房间面板 */
@Composable
internal fun ListenTogetherSheetContent(
    room: com.cloudmusic.md3.core.model.ListenTogetherRoom?,
    isBusy: Boolean,
    onCreateRoom: () -> Unit,
    onEndRoom: () -> Unit,
    onCopyShareUrl: (String) -> Unit,
    onSystemShareUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "一起听（网易云官方互通）",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        if (room != null) {
            Text(
                text = "房间号：${room.roomId} · 状态：${if (room.members.size >= 2) "双人同听中" else "等待好友加入"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            if (room.members.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    room.members.forEach { member ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AsyncImage(
                                model = member.avatarUrl,
                                contentDescription = member.nickname,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = member.nickname,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onCopyShareUrl(room.shareUrl) },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("复制邀请链接")
                }
                Button(
                    onClick = { onSystemShareUrl(room.shareUrl) },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("邀请好友")
                }
            }
            OutlinedButton(
                onClick = onEndRoom,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("结束一起听", color = MaterialTheme.colorScheme.error)
            }
        } else {
            Text(
                text = "创建官方房间后，好友在网易云音乐 App 点开邀请链接即可与你实时同步切歌、暂停与播放进度。如需加入好友房间，可在「我的」页面右上角输入链接进入。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onCreateRoom,
                enabled = !isBusy,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.People, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isBusy) "正在连接..." else "创建一起听房间")
            }
        }
    }
}

/** 一起听共享歌单面板（支持共同喜好推荐 +10 首、单曲喜欢、收藏进其他歌单、切歌与移出） */
@Composable
internal fun TogetherSharedQueueSheetContent(
    tracks: List<Track>,
    activeTrackId: Long?,
    likedTrackIds: Set<Long>,
    isRecommending: Boolean,
    onRecommendSharedTracks: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onToggleLike: (Track) -> Unit,
    onCollectToPlaylist: (Track) -> Unit,
    onRemoveTrack: (Track) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.72f)
            .padding(horizontal = 12.dp)
            .padding(bottom = 24.dp)
    ) {
        Text(
            text = "当前正在一起听 (${tracks.size})",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
        Text(
            text = "点击歌曲同步切歌，在外部点击任意歌曲可直接加入此列表",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
        )
        Spacer(Modifier.height(10.dp))
        // 根据共同喜好推荐（一键加入 10 首共同风格歌曲）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
                .clickable(enabled = !isRecommending, onClick = onRecommendSharedTracks)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isRecommending) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isRecommending) "正在挑选共同风格歌曲..." else "根据共同喜好推荐",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = "一键加入 10 首共同风格感兴趣的歌曲",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                )
            }
            Text(
                text = "+10 首",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(8.dp))
        if (tracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "正在同步一起听专属歌单…\n也可在外部歌单点击「⋮」点歌加入",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
            itemsIndexed(tracks, key = { idx, t -> "${idx}_${t.id}" }) { _, track ->
                val isCurrent = track.id == activeTrackId
                val isLiked = likedTrackIds.contains(track.id) || track.isLiked
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            else Color.Transparent
                        )
                        .clickable { onPlayTrack(track) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artistText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // 单独按钮：喜欢
                    IconButton(onClick = { onToggleLike(track) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "喜欢",
                            tint = if (isLiked) Color(0xFFFF4D6D) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    // 单独按钮：收藏进其他歌单
                    IconButton(onClick = { onCollectToPlaylist(track) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = "收藏到歌单",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    // 单独按钮：移出一起听歌单
                    IconButton(onClick = { onRemoveTrack(track) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "移出一起听",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        }
    }
}
