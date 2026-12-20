package com.cloudmusic.md3.feature.player

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.cloudmusic.md3.core.designsystem.components.AmbientCoverBackground
import com.cloudmusic.md3.core.designsystem.components.Md3MusicProgressBar
import com.cloudmusic.md3.core.designsystem.components.QualityBadgePill
import com.cloudmusic.md3.core.designsystem.components.CreatePlaylistDialog
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.designsystem.components.ImageCropDialog
import com.cloudmusic.md3.core.designsystem.components.sizedNcmImageUrl
import com.cloudmusic.md3.core.designsystem.theme.LocalAlbumPalette
import com.cloudmusic.md3.core.model.ChorusSegment
import com.cloudmusic.md3.core.model.LyricDocument
import com.cloudmusic.md3.core.model.LyricLine
import com.cloudmusic.md3.core.model.PlayMode
import com.cloudmusic.md3.core.model.PlaybackSource
import com.cloudmusic.md3.core.model.SongListenersInfo
import com.cloudmusic.md3.core.model.Track

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FullPlayerScreen(
    onDismiss: () -> Unit,
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenUserProfile: (Long) -> Unit = {},
    onOpenUserProfileFromComments: (Long) -> Unit = onOpenUserProfile,
    initialOpenComments: Boolean = false,
    onConsumeInitialOpenComments: () -> Unit = {},
    resetToCoverTick: Int = 0,
    isVisible: Boolean = true,
    isActiveOverlay: Boolean = true,
    freezeHighFreqTicks: Boolean = false,
    isRoamMode: Boolean = false,
    onFmDislike: (() -> Unit)? = null,
    onFmPrevious: (() -> Unit)? = null,
    canFmPrevious: Boolean = true,
    onFmNext: (() -> Unit)? = null,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    // 隐藏态或展开/收起过渡期间冻结 60ms 进度流，避免离屏纹理反复重绘导致动画掉帧
    val liveProgressActive = isActiveOverlay && !freezeHighFreqTicks
    val playerState by remember(viewModel, liveProgressActive) {
        if (liveProgressActive) viewModel.playerState else kotlinx.coroutines.flow.flowOf(viewModel.playerState.value)
    }.collectAsStateWithLifecycle(initialValue = viewModel.playerState.value)
    val lyrics by remember(viewModel, liveProgressActive) {
        if (liveProgressActive) viewModel.lyrics else kotlinx.coroutines.flow.flowOf(viewModel.lyrics.value)
    }.collectAsStateWithLifecycle(initialValue = viewModel.lyrics.value)
    val likedIds by viewModel.likedTrackIds.collectAsStateWithLifecycle()
    val effectConfig by viewModel.audioEffectConfig.collectAsStateWithLifecycle()
    val customPresets by viewModel.customEqPresets.collectAsStateWithLifecycle()
    val commentState by viewModel.commentState.collectAsStateWithLifecycle()
    val floorState by viewModel.floorState.collectAsStateWithLifecycle()
    val artistAvatars by viewModel.artistAvatars.collectAsStateWithLifecycle()
    val userCreatedPlaylists by viewModel.userCreatedPlaylists.collectAsStateWithLifecycle()
    val togetherRoom by viewModel.togetherRoom.collectAsStateWithLifecycle()
    val togetherSharedQueue by viewModel.togetherSharedQueue.collectAsStateWithLifecycle()
    val isTogetherBusy by viewModel.isTogetherBusy.collectAsStateWithLifecycle()
    val isTogetherRecommending by viewModel.isTogetherRecommending.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val sleepTimerRemainingMs by viewModel.sleepTimerRemainingMs.collectAsStateWithLifecycle()
    val sleepTimerStopAfterTrack by viewModel.sleepTimerStopAfterTrack.collectAsStateWithLifecycle()
    val userPrefs by viewModel.preferences.collectAsStateWithLifecycle()
    val currentUserAvatarUrl by viewModel.currentUserAvatarUrl.collectAsStateWithLifecycle()
    val songListeners by viewModel.songListeners.collectAsStateWithLifecycle()
    val isLoadingListeners by viewModel.isLoadingListeners.collectAsStateWithLifecycle()

    val palette = LocalAlbumPalette.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val coverPlayScale by animateFloatAsState(
        targetValue = if (playerState.isPlaying || freezeHighFreqTicks) 1.0f else 0.90f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 320f),
        label = "coverPlayScale"
    )

    // 封面与左上角持久封面+歌词切换状态（每次点击歌曲打开播放页时同步重置为封面页，绝不闪现歌词页）
    var showLyrics by remember(resetToCoverTick) { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showDownloadQualitySheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var showListenersRadar by remember { mutableStateOf(false) }
    var showSecondaryMenuSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = isVisible && !isRoamMode && !showCommentsSheet && !showListenersRadar, onBack = onDismiss)
    BackHandler(enabled = isVisible && showCommentsSheet) { showCommentsSheet = false }
    BackHandler(enabled = isVisible && showListenersRadar) { showListenersRadar = false }

    LaunchedEffect(initialOpenComments) {
        if (initialOpenComments) {
            showCommentsSheet = true
            onConsumeInitialOpenComments()
        }
    }
    var showEqSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showArtistPicker by remember { mutableStateOf(false) }
    var showVolumeSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showAddToPlaylistSheet by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var pendingAddToPlaylistTrack by remember { mutableStateOf<com.cloudmusic.md3.core.model.Track?>(null) }
    var showTogetherSheet by remember { mutableStateOf(false) }

    val track = playerState.currentTrack
    val isLiked = track != null && (likedIds.contains(track.id) || track.isLiked)
    val showOnlineListenersFeature = track != null &&
        track.id > 0L &&
        playerState.playbackSource == PlaybackSource.ONLINE

    // 仅在线曲库歌曲拉取当前在听人数与听众雷达（云盘与本地下载不启用）
    LaunchedEffect(track?.id, playerState.playbackSource, isVisible) {
        if (isVisible && track != null && showOnlineListenersFeature) {
            viewModel.loadSongListeners(track.id, playerState.playbackSource)
        } else if (!showOnlineListenersFeature) {
            showListenersRadar = false
            viewModel.loadSongListeners(0L, playerState.playbackSource)
        }
    }

    val animatedBackdrop by animateColorAsState(
        targetValue = palette.deepBackdrop,
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "playerRootBackdrop"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(animatedBackdrop)
            // 仅在播放页可见时拦截空白区域点击，防止穿透到底层迷你歌栏
            .then(
                if (isVisible) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                } else {
                    Modifier
                }
            )
    ) {
        AmbientCoverBackground(
            primaryGlow = palette.primaryGlow,
            secondaryGlow = palette.secondaryGlow,
            deepBackdrop = palette.deepBackdrop,
            modifier = Modifier.fillMaxSize()
        )

        if (track == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无正在播放的歌曲", color = Color.White.copy(alpha = 0.7f))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 10.dp)
                    .padding(bottom = if (isRoamMode) 74.dp else 0.dp)
            ) {
                // 顶部操作栏（收起/漫游标题、音质徽章、更多菜单）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isRoamMode) {
                        Text(
                            text = "私人漫游",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    } else {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "收起播放页",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    // 顶部居中音质徽章与音效状态（一起听入口已移至二级菜单，双人头像仍保留展示）
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showQualitySheet = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        QualityBadgePill(
                            text = playerState.activePlaybackUrl?.actualQuality?.shortBadge
                                ?: playerState.preferredQuality.shortBadge
                        )
                        if (effectConfig.enabled) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = "音效已开启",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    IconButton(onClick = { showSecondaryMenuSheet = true }) {
                        Icon(
                            Icons.Rounded.MoreHoriz,
                            contentDescription = "二级实用菜单",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // 一起听模式：封面/歌词上方展示双人头像 + 耳机连线视觉头（参考官方一起听）
                togetherRoom?.let { activeRoom ->
                    TogetherAvatarsHeader(
                        room = activeRoom,
                        onClick = { showTogetherSheet = true }
                    )
                }

                // 延迟避开入场动画后再预加载相邻曲目封面（下 2 首 + 上 1 首），避免首帧争抢解码资源
                LaunchedEffect(isVisible, playerState.currentIndex, playerState.queue) {
                    if (!isVisible) return@LaunchedEffect
                    val queue = playerState.queue
                    if (queue.size <= 1) return@LaunchedEffect
                    kotlinx.coroutines.delay(480L)
                    val loader = coil3.SingletonImageLoader.get(context)
                    val cur = playerState.currentIndex
                    listOf(cur + 1, cur + 2, cur - 1)
                        .distinct()
                        .filter { it in queue.indices && it != cur }
                        .forEach { idx ->
                            val neighbor = queue[idx]
                            val url = sizedNcmImageUrl(neighbor.coverUrl, 720) ?: neighbor.coverUrl
                            if (!url.isNullOrBlank()) {
                                val key = "player_cover_${neighbor.id}_hd"
                                loader.enqueue(
                                    ImageRequest.Builder(context)
                                        .data(url)
                                        .memoryCacheKey(key)
                                        .build()
                                )
                            }
                        }
                }

                // 统一大封面与歌词左上角小封面的内存缓存请求（同 Key 零重下，且 CDN 参数失败自动回退原图 URL）
                var useRawCoverFallback by remember(track.id, track.coverUrl) { mutableStateOf(false) }
                val coverCacheKey = "player_cover_${track.id}_${if (useRawCoverFallback) "raw" else "hd"}"
                val coverImageModel = remember(track.id, track.coverUrl, useRawCoverFallback) {
                    val targetUrl = if (useRawCoverFallback) {
                        track.coverUrl?.replaceFirst("http://", "https://")
                    } else {
                        sizedNcmImageUrl(track.coverUrl, 720) ?: track.coverUrl
                    }
                    ImageRequest.Builder(context)
                        .data(targetUrl)
                        .memoryCacheKey(coverCacheKey)
                        .placeholderMemoryCacheKey(coverCacheKey)
                        .crossfade(false)
                        .build()
                }

                // 主舞台：大封面与左上角小封面+歌词共享元素切换
                // 封面与歌词交互隔离，防止误触跳转歌词进度
                SharedTransitionLayout(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AnimatedContent(
                        targetState = showLyrics,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "coverLyricsTransition"
                    ) { lyricsMode ->
                        if (!lyricsMode) {
                            // 大封面模式：点击封面或空白区域进入歌词
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { showLyrics = true },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Spacer(Modifier.weight(0.85f))
                                AsyncImage(
                                    model = coverImageModel,
                                    contentDescription = track.name,
                                    contentScale = ContentScale.Crop,
                                    onError = {
                                        if (!useRawCoverFallback && !track.coverUrl.isNullOrBlank()) {
                                            useRawCoverFallback = true
                                        }
                                    },
                                    modifier = Modifier
                                        .sharedElement(
                                            state = rememberSharedContentState(key = "album_cover"),
                                            animatedVisibilityScope = this@AnimatedContent,
                                            boundsTransform = { _, _ ->
                                                spring(
                                                    dampingRatio = 0.70f,
                                                    stiffness = 300f
                                                )
                                            }
                                        )
                                        .fillMaxWidth(0.84f)
                                        .aspectRatio(1f)
                                        .graphicsLayer {
                                            scaleX = coverPlayScale
                                            scaleY = coverPlayScale
                                        }
                                        .clip(RoundedCornerShape(28.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                )
                                Spacer(Modifier.height(14.dp))
                                // 歌曲正在听人数徽章（在线曲库歌曲展示，云盘与本地下载不显示；点击查看同听雷达）
                                if (showOnlineListenersFeature && songListeners != null && songListeners!!.trackId == track.id) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color.White.copy(alpha = 0.12f))
                                                .clickable { showListenersRadar = true }
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF4ADE80))
                                            )
                                            Text(
                                                text = "${songListeners!!.countDisplay}人",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White.copy(alpha = 0.90f)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                } else {
                                    Spacer(Modifier.height(8.dp))
                                }
                                Text(
                                    text = track.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { showLyrics = true },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                clipboard.setText(AnnotatedString(track.name))
                                                DynamicIslandNotifier.post(
                                                    "已复制歌名",
                                                    track.name,
                                                    DynamicPillType.SUCCESS,
                                                    durationMs = 1800L
                                                )
                                            }
                                        )
                                )
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = track.artistText,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Color.White.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(enabled = track.artists.any { it.id > 0L }) {
                                                val validArtists = track.artists.filter { it.id > 0L }
                                                if (validArtists.size == 1) {
                                                    onDismiss()
                                                    onOpenArtist(validArtists.first().id)
                                                } else if (validArtists.size > 1) {
                                                    showArtistPicker = true
                                                }
                                            }
                                            .padding(vertical = 2.dp, horizontal = 2.dp)
                                    )
                                }
                                // 封面页实时单句歌词预览：置于歌手与操作栏之间靠下居中位置
                                val activeCoverLine = remember(lyrics, playerState.positionMs) {
                                    lyrics?.let { doc ->
                                        val idx = doc.activeIndexAt(playerState.positionMs)
                                        if (idx >= 0) doc.lines.getOrNull(idx) else doc.lines.firstOrNull()
                                    }
                                }
                                Spacer(Modifier.weight(0.75f))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AnimatedContent(
                                        targetState = activeCoverLine,
                                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                                        label = "coverSingleLyricLine"
                                    ) { line ->
                                        if (line != null && line.text.isNotBlank()) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(
                                                    text = line.text,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = Color.White.copy(alpha = 0.90f),
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val trans = line.translatedText?.takeIf { it.isNotBlank() }
                                                if (trans != null) {
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(
                                                        text = trans,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = Color.White.copy(alpha = 0.62f),
                                                        textAlign = TextAlign.Center,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.weight(0.35f))
                            }
                        } else {
                            // 歌词模式：左上角持久小封面 + 同步逐字歌词
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { showLyrics = false }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = coverImageModel,
                                        contentDescription = track.name,
                                        contentScale = ContentScale.Crop,
                                        onError = {
                                            if (!useRawCoverFallback && !track.coverUrl.isNullOrBlank()) {
                                                useRawCoverFallback = true
                                            }
                                        },
                                        modifier = Modifier
                                            .sharedElement(
                                                state = rememberSharedContentState(key = "album_cover"),
                                                animatedVisibilityScope = this@AnimatedContent,
                                                boundsTransform = { _, _ ->
                                                    spring(
                                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                                        stiffness = Spring.StiffnessLow
                                                    )
                                                }
                                            )
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = track.artistText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White.copy(alpha = 0.70f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    // 仅日语/粤语且存在注音时显示「音」按钮
                                    val showRomanizeToggle = remember(lyrics) { isJapaneseOrCantoneseLyrics(lyrics) }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (showRomanizeToggle) {
                                            LyricTogglePill(
                                                label = "音",
                                                active = userPrefs.showRomanizedLyrics,
                                                available = true,
                                                onClick = { viewModel.toggleRomanizedLyrics() }
                                            )
                                        }
                                        if (lyrics?.hasTranslation == true) {
                                            LyricTogglePill(
                                                label = "译",
                                                active = userPrefs.showTranslatedLyrics,
                                                available = true,
                                                onClick = { viewModel.toggleTranslatedLyrics() }
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                val lyricsInteractive = showLyrics && !transition.isRunning
                                val allowRomanized = remember(lyrics) { isJapaneseOrCantoneseLyrics(lyrics) }
                                SynchronizedLyricsView(
                                    lyricDocument = lyrics,
                                    positionMs = playerState.positionMs,
                                    showRomanized = allowRomanized && userPrefs.showRomanizedLyrics,
                                    showTranslated = userPrefs.showTranslatedLyrics,
                                    seekEnabled = lyricsInteractive,
                                    onSeekToLine = { if (lyricsInteractive) viewModel.playerController.seekTo(it) },
                                    onTapEmpty = { showLyrics = false },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                // Level-1 Quick Action Strip: Account Like / Download / Comments / Quality / Romanization (音) / EQ
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 单击喜欢/取消喜欢，长按添加到指定歌单
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = { viewModel.toggleAccountLike() },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showAddToPlaylistSheet = true
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "喜欢（长按添加到歌单）",
                            tint = if (isLiked) Color(0xFFFF4D6D) else Color.White
                        )
                    }
                    // 单击按默认音质下载，长按弹出 MD3 音质选择下载
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = { viewModel.downloadCurrentTrack() },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showDownloadQualitySheet = true
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = "下载歌曲（长按选择音质）",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = {
                        viewModel.loadComments()
                        showCommentsSheet = true
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.Comment, contentDescription = "歌曲评论", tint = Color.White)
                    }
                    IconButton(onClick = { showEqSheet = true }) {
                        Icon(
                            Icons.Rounded.Equalizer,
                            contentDescription = "音效均衡器",
                            tint = if (effectConfig.enabled) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                    IconButton(onClick = { showVolumeSheet = true }) {
                        Icon(
                            Icons.Rounded.VolumeUp,
                            contentDescription = "调整音量",
                            tint = Color.White
                        )
                    }
                }

                // 可定制高潮进度条
                ChorusProgressSection(
                    positionMs = playerState.positionMs,
                    durationMs = playerState.durationMs,
                    isPlaying = playerState.isPlaying,
                    progressBarStyleName = userPrefs.progressBarStyle.name,
                    chorusSegments = playerState.chorusSegments,
                    onSeek = {
                        // 必须在 seekTo 之前抓取当前播放态，避免 ExoPlayer 缓冲瞬间将 isPlaying 置为 false 导致误发 PAUSE
                        val wasPlaying = playerState.isPlaying
                        viewModel.playerController.seekTo(it)
                        viewModel.reportTogetherCommand(
                            commandType = if (wasPlaying) "PLAY" else "PAUSE",
                            overrideProgressMs = it,
                            overridePlaying = wasPlaying
                        )
                    }
                )

                Spacer(Modifier.height(6.dp))

                // 主播控栏（模式/不喜欢、上一曲、播放暂停、下一曲、队列）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isRoamMode && onFmDislike != null) {
                        IconButton(onClick = onFmDislike) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "不喜欢", tint = Color.White)
                        }
                    } else {
                        IconButton(onClick = { viewModel.playerController.cyclePlayMode() }) {
                            val modeIcon = when (playerState.playMode) {
                                PlayMode.SEQUENCE -> Icons.Rounded.Repeat
                                PlayMode.SINGLE -> Icons.Rounded.RepeatOne
                                PlayMode.SHUFFLE -> Icons.Rounded.Shuffle
                            }
                            Icon(modeIcon, contentDescription = playerState.playMode.label, tint = Color.White)
                        }
                    }
                    val prevEnabled = if (togetherRoom != null) true else if (isRoamMode) canFmPrevious else true
                    IconButton(
                        enabled = prevEnabled,
                        onClick = {
                            if (togetherRoom != null) {
                                viewModel.skipTogetherPrevious()
                            } else if (isRoamMode && onFmPrevious != null) {
                                onFmPrevious()
                            } else {
                                viewModel.playerController.skipPrevious()
                            }
                        }
                    ) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "上一曲",
                            tint = if (prevEnabled) Color.White else Color.White.copy(alpha = 0.28f),
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    FilledIconButton(
                        onClick = {
                            val targetPlaying = !playerState.isPlaying
                            viewModel.playerController.togglePlayPause()
                            viewModel.reportTogetherCommand(
                                commandType = if (targetPlaying) "PLAY" else "PAUSE",
                                overridePlaying = targetPlaying
                            )
                        },
                        shape = CircleShape,
                        modifier = Modifier.size(66.dp)
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playerState.isPlaying) "暂停" else "播放",
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    IconButton(onClick = {
                        if (togetherRoom != null) {
                            viewModel.skipTogetherNext()
                        } else if (isRoamMode && onFmNext != null) {
                            onFmNext()
                        } else {
                            viewModel.playerController.skipNext()
                        }
                    }) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "下一曲", tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                    IconButton(onClick = { showQueueSheet = true }) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "播放队列", tint = Color.White)
                    }
                }
            }
        }
    }

    // 长按红心 / 一起听共同歌单收藏：添加到指定歌单弹窗（支持直接新建歌单并收藏）
    if (showAddToPlaylistSheet || pendingAddToPlaylistTrack != null) {
        val targetTrack = pendingAddToPlaylistTrack
        ModalBottomSheet(onDismissRequest = {
            showAddToPlaylistSheet = false
            pendingAddToPlaylistTrack = null
        }) {
            AddToPlaylistSheetContent(
                playlists = userCreatedPlaylists,
                onCreateNewPlaylist = {
                    showAddToPlaylistSheet = false
                    showCreatePlaylistDialog = true
                },
                onSelectPlaylist = { playlist ->
                    showAddToPlaylistSheet = false
                    pendingAddToPlaylistTrack = null
                    if (targetTrack != null) {
                        viewModel.addTrackToPlaylist(playlist, targetTrack)
                    } else {
                        viewModel.addCurrentTrackToPlaylist(playlist)
                    }
                }
            )
        }
    }

    if (showCreatePlaylistDialog) {
        val targetForNewPl = pendingAddToPlaylistTrack ?: track
        var newPlCoverBytes by remember { mutableStateOf<ByteArray?>(null) }
        var pendingPlCropUri by remember { mutableStateOf<Uri?>(null) }
        val newPlCoverPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            if (uri != null) pendingPlCropUri = uri
        }
        CreatePlaylistDialog(
            selectedCoverBytes = newPlCoverBytes,
            onPickCoverClick = { newPlCoverPicker.launch("image/*") },
            onDismiss = {
                showCreatePlaylistDialog = false
                pendingAddToPlaylistTrack = null
            },
            onCreate = { name, isPrivate ->
                showCreatePlaylistDialog = false
                pendingAddToPlaylistTrack = null
                viewModel.createPlaylistAndAddTrack(name, isPrivate, newPlCoverBytes, targetForNewPl)
            }
        )
        pendingPlCropUri?.let { uri ->
            ImageCropDialog(
                imageUri = uri,
                title = "裁剪歌单封面",
                circularOverlay = false,
                onDismiss = { pendingPlCropUri = null },
                onConfirmCropped = { bytes ->
                    pendingPlCropUri = null
                    newPlCoverBytes = bytes
                }
            )
        }
    }

    // 音质选择弹窗
    if (showQualitySheet) {
        ModalBottomSheet(onDismissRequest = { showQualitySheet = false }) {
            QualitySelectorSheet(
                selected = playerState.preferredQuality,
                onSelect = {
                    viewModel.selectQuality(it)
                    showQualitySheet = false
                }
            )
        }
    }

    // 评论区原位滑出层（脱离 ModalBottomSheet 手势抢占，120Hz 原生丝滑滑动 + 页内展开二级回复）
    AnimatedVisibility(
        visible = showCommentsSheet,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(150)),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.52f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { showCommentsSheet = false }
                )
        )
    }

    // 同听雷达浮层（点击「● XX人」展开，同心圆雷达展示正在听的用户，点击头像直达对方主页）
    AnimatedVisibility(
        visible = showListenersRadar && showOnlineListenersFeature && track != null,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(180)),
        modifier = Modifier.fillMaxSize()
    ) {
        if (track != null) {
            SongListenersRadarOverlay(
                track = track,
                info = songListeners,
                isLoading = isLoadingListeners,
                myAvatarUrl = currentUserAvatarUrl,
                deepBackdrop = animatedBackdrop,
                onClose = { showListenersRadar = false },
                onOpenUser = { uid -> onOpenUserProfileFromComments(uid) }
            )
        }
    }

    AnimatedVisibility(
        visible = showCommentsSheet,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
            initialOffsetY = { it }
        ),
        exit = slideOutVertically(
            animationSpec = tween(180),
            targetOffsetY = { it }
        ),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                CommentsSheetContent(
                    state = commentState,
                    onClose = { showCommentsSheet = false },
                    onSortChange = { viewModel.loadComments(it) },
                    onLoadMore = { viewModel.loadMoreComments() },
                    onLikeComment = { viewModel.toggleCommentLike(it) },
                    onReplyClick = { target, parentId -> viewModel.setReplyTarget(target, parentId) },
                    onClearReply = { viewModel.setReplyTarget(null, null) },
                    onToggleInlineReplies = { viewModel.toggleInlineReplies(it) },
                    onLoadMoreInlineReplies = { viewModel.loadMoreInlineReplies(it) },
                    onLikeInlineReply = { parentId, reply -> viewModel.toggleInlineReplyLike(parentId, reply) },
                    onSaveScrollPosition = { idx, offset -> viewModel.saveCommentsScrollPosition(idx, offset) },
                    onOpenAuthorProfile = { uid ->
                        // 保持评论区展开态，返回时直接原位呈现，不再重播进入播放页和打开评论区动画
                        onOpenUserProfileFromComments(uid)
                    },
                    onSubmit = { viewModel.submitComment(it) }
                )
            }
        }
    }

    // 多歌手选择弹窗（展示真实头像）
    if (showArtistPicker && track != null) {
        val validArtists = remember(track) { track.artists.filter { it.id > 0L } }
        LaunchedEffect(validArtists) {
            viewModel.resolveArtistAvatars(validArtists)
        }
        ModalBottomSheet(onDismissRequest = { showArtistPicker = false }) {
            ArtistPickerSheetContent(
                artists = validArtists,
                resolvedAvatars = artistAvatars,
                onSelectArtist = { artistId ->
                    showArtistPicker = false
                    onDismiss()
                    onOpenArtist(artistId)
                }
            )
        }
    }

    // 二级实用菜单（MD3 胶囊风格：一起听、分享、查看歌手、所在专辑、定时关闭、倍速播放、音质、音效、下载、封面）
    if (showSecondaryMenuSheet) {
        val currentQualityLabel = (playerState.activePlaybackUrl?.actualQuality ?: playerState.preferredQuality).label
        ModalBottomSheet(onDismissRequest = { showSecondaryMenuSheet = false }) {
            SecondaryMenuSheetContent(
                track = track,
                currentQualityLabel = currentQualityLabel,
                isInTogetherRoom = togetherRoom != null,
                playbackSpeed = playbackSpeed,
                sleepTimerRemainingMs = sleepTimerRemainingMs,
                sleepTimerStopAfterTrack = sleepTimerStopAfterTrack,
                desktopLyricsEnabled = userPrefs.desktopLyricsEnabled,
                desktopLyricsLocked = userPrefs.desktopLyricsLocked,
                onOpenArtist = { artistId ->
                    showSecondaryMenuSheet = false
                    onDismiss()
                    onOpenArtist(artistId)
                },
                onOpenArtistPicker = {
                    showSecondaryMenuSheet = false
                    showArtistPicker = true
                },
                onOpenAlbum = { albumId ->
                    showSecondaryMenuSheet = false
                    onDismiss()
                    onOpenAlbum(albumId)
                },
                onOpenSleepTimer = {
                    showSecondaryMenuSheet = false
                    showSleepTimerSheet = true
                },
                onOpenSpeed = {
                    showSecondaryMenuSheet = false
                    showSpeedSheet = true
                },
                onToggleDesktopLyrics = {
                    showSecondaryMenuSheet = false
                    viewModel.toggleDesktopLyrics(
                        canDrawOverlays = android.provider.Settings.canDrawOverlays(context)
                    ) {
                        val intent = Intent(
                            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(intent) }
                    }
                },
                onOpenQuality = {
                    showSecondaryMenuSheet = false
                    showQualitySheet = true
                },
                onOpenListenTogether = {
                    showSecondaryMenuSheet = false
                    showTogetherSheet = true
                },
                onShareTrack = {
                    showSecondaryMenuSheet = false
                    track?.let { t ->
                        val shareUrl = "https://music.163.com/song?id=${t.id}"
                        val shareText = "分享单曲《${t.name}》- ${t.artistText}：$shareUrl"
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, t.name)
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(intent, "分享歌曲链接"))
                    }
                },
                onDownloadCover = {
                    showSecondaryMenuSheet = false
                    viewModel.downloadCurrentCover()
                },
                onOpenEq = {
                    showSecondaryMenuSheet = false
                    showEqSheet = true
                },
                onDownloadTrack = {
                    showSecondaryMenuSheet = false
                    viewModel.downloadCurrentTrack()
                }
            )
        }
    }

    // 定时关闭面板
    if (showSleepTimerSheet) {
        ModalBottomSheet(onDismissRequest = { showSleepTimerSheet = false }) {
            SleepTimerSheetContent(
                remainingMs = sleepTimerRemainingMs,
                stopAfterTrack = sleepTimerStopAfterTrack,
                onSelectMinutes = { min ->
                    viewModel.setSleepTimerMinutes(min)
                    showSleepTimerSheet = false
                },
                onSelectAfterTrack = {
                    viewModel.setSleepTimerAfterCurrentTrack()
                    showSleepTimerSheet = false
                },
                onCancel = {
                    viewModel.cancelSleepTimer()
                    showSleepTimerSheet = false
                }
            )
        }
    }

    // 倍速播放面板
    if (showSpeedSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            PlaybackSpeedSheetContent(
                currentSpeed = playbackSpeed,
                onSetSpeed = { viewModel.setPlaybackSpeed(it) }
            )
        }
    }

    // 长按下载弹出：选择下载音质（MD3 胶囊风格）
    if (showDownloadQualitySheet) {
        ModalBottomSheet(onDismissRequest = { showDownloadQualitySheet = false }) {
            QualitySelectorSheet(
                selected = userPrefs.downloadQuality,
                title = "选择下载音质",
                subtitle = "按所选音质下载当前歌曲，并同步保存离线歌词",
                onSelect = { quality ->
                    showDownloadQualitySheet = false
                    viewModel.downloadCurrentTrack(overrideQuality = quality)
                }
            )
        }
    }

    // 网易云官方「一起听」房间面板
    if (showTogetherSheet) {
        ModalBottomSheet(onDismissRequest = { showTogetherSheet = false }) {
            ListenTogetherSheetContent(
                room = togetherRoom,
                isBusy = isTogetherBusy,
                onCreateRoom = { viewModel.createListenTogetherRoom() },
                onEndRoom = {
                    viewModel.endListenTogetherRoom()
                    showTogetherSheet = false
                },
                onCopyShareUrl = { url ->
                    clipboard.setText(AnnotatedString(url))
                    com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier.post(
                        title = "已复制一起听邀请链接",
                        subtitle = "发送给网易云好友即可加入同听",
                        type = com.cloudmusic.md3.core.designsystem.components.DynamicPillType.SUCCESS
                    )
                },
                onSystemShareUrl = { url ->
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "快来和我一起听歌吧：$url")
                    }
                    context.startActivity(Intent.createChooser(intent, "邀请好友一起听"))
                }
            )
        }
    }

    // 10 段均衡器与预设弹窗
    if (showEqSheet) {
        ModalBottomSheet(onDismissRequest = { showEqSheet = false }) {
            AudioEffectsSheetContent(
                config = effectConfig,
                customPresets = customPresets,
                onApplyPreset = { viewModel.playerController.applyEqPreset(it) },
                onUpdateConfig = { viewModel.playerController.updateAudioEffect(it) },
                onSaveCustomPreset = { viewModel.playerController.saveCustomEqPreset(it) }
            )
        }
    }

    // 媒体音量调节弹窗
    if (showVolumeSheet) {
        ModalBottomSheet(onDismissRequest = { showVolumeSheet = false }) {
            VolumeControlSheetContent()
        }
    }

    // 播放队列弹窗（一起听模式下自动展示双方共同歌单，带独立喜欢/收藏/移出按钮）
    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            if (togetherRoom != null) {
                TogetherSharedQueueSheetContent(
                    tracks = togetherSharedQueue,
                    activeTrackId = playerState.currentTrack?.id,
                    likedTrackIds = likedIds,
                    isRecommending = isTogetherRecommending,
                    onRecommendSharedTracks = { viewModel.recommendTogetherSharedTracks() },
                    onPlayTrack = { selected ->
                        viewModel.playTogetherSharedTrack(selected)
                        showQueueSheet = false
                    },
                    onToggleLike = { viewModel.toggleLikeForTrack(it) },
                    onCollectToPlaylist = {
                        showQueueSheet = false
                        pendingAddToPlaylistTrack = it
                    },
                    onRemoveTrack = { viewModel.removeTogetherSharedTrack(it.id) }
                )
            } else {
                QueueSheetContent(
                    queue = playerState.queue,
                    currentIndex = playerState.currentIndex,
                    onSelectIndex = { idx ->
                        viewModel.playerController.playTracks(playerState.queue, idx)
                        showQueueSheet = false
                    }
                )
            }
        }
    }
}

/** 一起听顶部双人头像 + 耳机线连接视觉组件 */
@Composable
private fun TogetherAvatarsHeader(
    room: com.cloudmusic.md3.core.model.ListenTogetherRoom,
    onClick: () -> Unit
) {
    val leftMember = room.members.getOrNull(0)
    val rightMember = room.members.getOrNull(1)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(top = 4.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(126.dp)
                .height(52.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            // 底部耳机连线弧线
            Canvas(modifier = Modifier.fillMaxSize()) {
                val leftX = size.width * 0.24f
                val rightX = size.width * 0.76f
                val startY = size.height * 0.56f
                val bottomY = size.height * 0.96f
                val path = Path().apply {
                    moveTo(leftX, startY)
                    cubicTo(
                        leftX - 8.dp.toPx(), bottomY,
                        size.width * 0.42f, bottomY,
                        size.width * 0.5f, bottomY * 0.92f
                    )
                    cubicTo(
                        size.width * 0.58f, bottomY,
                        rightX + 8.dp.toPx(), bottomY,
                        rightX, startY
                    )
                }
                drawPath(
                    path = path,
                    color = Color.White.copy(alpha = 0.55f),
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TogetherAvatarCircle(
                    avatarUrl = leftMember?.avatarUrl,
                    contentDesc = leftMember?.nickname ?: "我"
                )
                TogetherAvatarCircle(
                    avatarUrl = rightMember?.avatarUrl,
                    contentDesc = rightMember?.nickname ?: "等待好友"
                )
            }
        }
        val statusText = when {
            rightMember != null && room.matchedDurationSec >= 60 ->
                "与 ${rightMember.nickname} 一起听了 ${room.matchedDurationSec / 60} 分钟"
            rightMember != null ->
                "正在与 ${rightMember.nickname} 一起听"
            else ->
                "等待好友加入中...（点击分享邀请）"
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TogetherAvatarCircle(
    avatarUrl: String?,
    contentDesc: String
) {
    if (!avatarUrl.isNullOrBlank()) {
        AsyncImage(
            model = sizedNcmImageUrl(avatarUrl, 160),
            contentDescription = contentDesc,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = contentDesc,
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun LyricTogglePill(
    label: String,
    active: Boolean,
    available: Boolean,
    onClick: () -> Unit
) {
    val bgColor = when {
        active && available -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f)
        active -> Color.White.copy(alpha = 0.22f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val textColor = when {
        active && available -> MaterialTheme.colorScheme.onPrimaryContainer
        active -> Color.White
        else -> Color.White.copy(alpha = if (available) 0.78f else 0.42f)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

@Composable
private fun SynchronizedLyricsView(
    lyricDocument: LyricDocument?,
    positionMs: Long,
    showRomanized: Boolean,
    showTranslated: Boolean,
    seekEnabled: Boolean,
    onSeekToLine: (Long) -> Unit,
    onTapEmpty: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val lines = lyricDocument?.lines.orEmpty()
    val activeIdx = remember(lines, positionMs) {
        lyricDocument?.activeIndexAt(positionMs) ?: -1
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    if (lines.isEmpty()) {
        Box(
            modifier = modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTapEmpty
            ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (lyricDocument?.isInstrumental == true) "纯音乐，请欣赏" else "暂无歌词",
                color = Color.White.copy(alpha = 0.65f),
                style = MaterialTheme.typography.titleMedium
            )
        }
    } else {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 48.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = modifier
        ) {
            itemsIndexed(lines) { idx, line ->
                val isCurrent = idx == activeIdx
                val nextLineStart = lines.getOrNull(idx + 1)?.timeMs ?: (line.endMs.takeIf { it > line.timeMs } ?: (line.timeMs + 4500L))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = seekEnabled) { onSeekToLine(line.timeMs) }
                        .padding(vertical = 5.dp, horizontal = 6.dp)
                ) {
                    // 罗马音/粤语注音显示在原词上方
                    if (showRomanized && !line.romanizedText.isNullOrBlank()) {
                        val romaAnnotated = remember(line.romanizedText, isCurrent, positionMs) {
                            buildProgressiveLineText(
                                text = line.romanizedText!!,
                                isCurrent = isCurrent,
                                lineStartMs = line.timeMs,
                                lineEndMs = nextLineStart,
                                positionMs = positionMs,
                                activeAlpha = 0.88f,
                                inactiveAlpha = 0.34f
                            )
                        }
                        Text(
                            text = romaAnnotated,
                            fontSize = if (isCurrent) 13.sp else 11.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.5.sp,
                            lineHeight = if (isCurrent) 18.sp else 15.sp
                        )
                        Spacer(Modifier.height(3.dp))
                    }

                    // 主歌词逐字变亮高亮
                    if (isCurrent) {
                        val karaokeText = buildVerbatimKaraokeText(
                            line = line,
                            fallbackEndMs = nextLineStart,
                            positionMs = positionMs
                        )
                        Text(
                            text = karaokeText,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 31.sp
                        )
                    } else {
                        Text(
                            text = line.text,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.36f),
                            lineHeight = 25.sp
                        )
                    }

                    // 翻译显示在原词下方
                    if (showTranslated && !line.translatedText.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = line.translatedText!!,
                            fontSize = if (isCurrent) 14.sp else 12.sp,
                            color = if (isCurrent) Color.White.copy(alpha = 0.80f) else Color.White.copy(alpha = 0.32f),
                            lineHeight = if (isCurrent) 20.sp else 17.sp
                        )
                    }
                }
            }
        }
    }
}

/** 构建逐字扫光高亮的 AnnotatedString */
private fun buildVerbatimKaraokeText(
    line: LyricLine,
    fallbackEndMs: Long,
    positionMs: Long
) = buildAnnotatedString {
    if (line.words.isNotEmpty()) {
        for (word in line.words) {
            val wDur = word.durationMs.coerceAtLeast(1L)
            val progress = ((positionMs - word.startMs).toFloat() / wDur.toFloat()).coerceIn(0f, 1f)
            val alpha = 0.36f + 0.64f * progress
            withStyle(SpanStyle(color = Color.White.copy(alpha = alpha))) {
                append(word.text)
            }
        }
    } else {
        val text = line.text
        val dur = (fallbackEndMs - line.timeMs).coerceAtLeast(400L)
        val frac = ((positionMs - line.timeMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        val exactPos = frac * text.length
        for (i in text.indices) {
            val charProgress = (exactPos - i).coerceIn(0f, 1f)
            val alpha = 0.36f + 0.64f * charProgress
            withStyle(SpanStyle(color = Color.White.copy(alpha = alpha))) {
                append(text[i])
            }
        }
    }
}

private fun buildProgressiveLineText(
    text: String,
    isCurrent: Boolean,
    lineStartMs: Long,
    lineEndMs: Long,
    positionMs: Long,
    activeAlpha: Float,
    inactiveAlpha: Float
) = buildAnnotatedString {
    if (!isCurrent) {
        withStyle(SpanStyle(color = Color.White.copy(alpha = inactiveAlpha))) {
            append(text)
        }
        return@buildAnnotatedString
    }
    val dur = (lineEndMs - lineStartMs).coerceAtLeast(400L)
    val frac = ((positionMs - lineStartMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    val exactPos = frac * text.length
    for (i in text.indices) {
        val p = (exactPos - i).coerceIn(0f, 1f)
        val alpha = inactiveAlpha + (activeAlpha - inactiveAlpha) * p
        withStyle(SpanStyle(color = Color.White.copy(alpha = alpha))) {
            append(text[i])
        }
    }
}

@Composable
private fun ChorusProgressSection(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    progressBarStyleName: String,
    chorusSegments: List<ChorusSegment>,
    onSeek: (Long) -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) dragFraction else (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    val chorusColor = MaterialTheme.colorScheme.primary

    Column(modifier = Modifier.fillMaxWidth()) {
        Md3MusicProgressBar(
            fraction = fraction,
            isPlaying = isPlaying,
            styleName = progressBarStyleName,
            activeColor = Color.White,
            inactiveColor = Color.White.copy(alpha = 0.24f),
            thumbColor = Color.White,
            chorusColor = chorusColor,
            chorusSegments = chorusSegments,
            durationMs = durationMs,
            onSeekStart = {
                dragging = true
                dragFraction = it
            },
            onSeekChange = { dragFraction = it },
            onSeekFinish = {
                dragging = false
                onSeek((it * safeDuration).toLong())
            }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatTimeMs(if (dragging) (dragFraction * safeDuration).toLong() else positionMs),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f)
            )
            if (chorusSegments.isNotEmpty()) {
                Text(
                    text = "✦ 跳转高潮",
                    style = MaterialTheme.typography.labelSmall,
                    color = chorusColor,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onSeek(chorusSegments.first().startMs) }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Text(
                text = formatTimeMs(durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f)
            )
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}

private val KANA_REGEX = Regex("[\\u3040-\\u30FF]")
private val CANTONESE_CHAR_REGEX = Regex("[嘅喺唔咗啲佢嘢咁係冇嚟睇畀諗搵邊嗰乜嘢]")
private val JYUTPING_TONE_REGEX = Regex("\\b[a-zA-Z]+[1-6]\\b")

/** 判断歌词是否为日语或粤语（仅日语/粤语且带注音时展示「音」按钮） */
/** 同听雷达全屏浮层：展示「XX人在听」及同心圆环绕听众头像，点击任意头像直达对方主页 */
@Composable
private fun SongListenersRadarOverlay(
    track: Track,
    info: SongListenersInfo?,
    isLoading: Boolean,
    myAvatarUrl: String?,
    deepBackdrop: Color,
    onClose: () -> Unit,
    onOpenUser: (Long) -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val users = info?.users.orEmpty()
    // 按画布宽高比例设计的 9 组错位槽位（内圈 4 人 + 外圈 5 人），充分利用竖屏上下空间
    val normalizedSlots = remember {
        listOf(
            -0.24f to -0.44f,
            0.84f to -0.40f,
            -0.88f to 0.16f,
            0.24f to 0.45f,
            0.52f to -0.86f,
            -0.90f to -0.82f,
            0.90f to 0.14f,
            -0.64f to 0.86f,
            0.78f to 0.86f
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(deepBackdrop)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶部返回栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "关闭在听雷达",
                        tint = Color.White
                    )
                }
            }

            // 居中标题与歌曲名
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "${info?.countDisplay ?: "--"}人在听",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${track.name} - ${track.artistText}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 同心圆听众雷达主视觉区
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {

                // 同心圆环背景：自然延伸铺满画布
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val baseR = minOf(size.width, size.height)
                    listOf(0.22f, 0.40f, 0.58f, 0.78f).forEachIndexed { idx, factor ->
                        drawCircle(
                            color = Color.White.copy(alpha = (0.09f - idx * 0.018f).coerceAtLeast(0.025f)),
                            radius = baseR * factor,
                            center = androidx.compose.ui.geometry.Offset(cx, cy),
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                    }
                }

                // 中心当前用户头像
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .background(primaryColor.copy(alpha = 0.25f))
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!myAvatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = myAvatarUrl,
                                contentDescription = "我",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "我",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "你正在听",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }

                // 环绕真实听众头像节点（结合宽屏/竖屏自适应与 AABB 防碰撞排斥，杜绝重叠）
                if (isLoading && users.isEmpty()) {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = primaryColor,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 24.dp)
                            .size(28.dp)
                    )
                } else {
                    val radarUsers = users.take(normalizedSlots.size)
                    val nodeW = 92f
                    val nodeH = 92f
                    val padX = 4f
                    val padY = 6f
                    val w = maxWidth.value
                    val h = maxHeight.value

                    val resolvedPositions = remember(w, h, radarUsers.size) {
                        val halfW = (w - nodeW) / 2f - padX
                        val halfH = (h - nodeH) / 2f - padY
                        val cx = w / 2f
                        val cy = h / 2f
                        val minX = padX
                        val maxX = (w - nodeW - padX).coerceAtLeast(minX)
                        val minY = padY
                        val maxY = (h - nodeH - padY).coerceAtLeast(minY)

                        val xs = FloatArray(radarUsers.size)
                        val ys = FloatArray(radarUsers.size)
                        for (i in radarUsers.indices) {
                            val (nx, ny) = normalizedSlots[i]
                            xs[i] = (cx + nx * halfW - nodeW / 2f).coerceIn(minX, maxX)
                            ys[i] = (cy + ny * halfH - nodeH / 2f).coerceIn(minY, maxY)
                        }

                        // 中心头像安全区（含底部“你正在听”文案与留白）
                        val centerBoxW = 104f
                        val centerBoxH = 112f
                        val reqW = nodeW + 6f
                        val reqH = nodeH + 6f

                        // 迭代分离碰撞：确保任何头像/文字既不撞中心，也不两两重叠
                        repeat(18) {
                            for (i in radarUsers.indices) {
                                val icx = xs[i] + nodeW / 2f
                                val icy = ys[i] + nodeH / 2f
                                val dxC = icx - cx
                                val dyC = icy - cy
                                val minDxC = (nodeW + centerBoxW) / 2f
                                val minDyC = (nodeH + centerBoxH) / 2f
                                val ovXC = minDxC - kotlin.math.abs(dxC)
                                val ovYC = minDyC - kotlin.math.abs(dyC)
                                if (ovXC > 0f && ovYC > 0f) {
                                    if (ovXC < ovYC) {
                                        xs[i] += if (dxC >= 0f) ovXC else -ovXC
                                    } else {
                                        ys[i] += if (dyC >= 0f) ovYC else -ovYC
                                    }
                                }
                            }
                            for (i in radarUsers.indices) {
                                for (j in i + 1 until radarUsers.size) {
                                    val dx = (xs[j] - xs[i])
                                    val dy = (ys[j] - ys[i])
                                    val ovX = reqW - kotlin.math.abs(dx)
                                    val ovY = reqH - kotlin.math.abs(dy)
                                    if (ovX > 0f && ovY > 0f) {
                                        if (ovX < ovY) {
                                            val shift = ovX / 2f + 0.5f
                                            val dir = if (dx >= 0f) 1f else -1f
                                            xs[i] -= dir * shift
                                            xs[j] += dir * shift
                                        } else {
                                            val shift = ovY / 2f + 0.5f
                                            val dir = if (dy >= 0f) 1f else -1f
                                            ys[i] -= dir * shift
                                            ys[j] += dir * shift
                                        }
                                    }
                                }
                            }
                            for (i in radarUsers.indices) {
                                xs[i] = xs[i].coerceIn(minX, maxX)
                                ys[i] = ys[i].coerceIn(minY, maxY)
                            }
                        }
                        List(radarUsers.size) { i -> xs[i].dp to ys[i].dp }
                    }

                    radarUsers.forEachIndexed { idx, user ->
                        val (posX, posY) = resolvedPositions[idx]
                        val avatarSize = if (idx < 4) 52.dp else 46.dp

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(x = posX, y = posY)
                                .width(nodeW.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenUser(user.userId) }
                                .padding(horizontal = 2.dp, vertical = 2.dp)
                        ) {
                            AsyncImage(
                                model = user.avatarUrl,
                                contentDescription = user.nickname,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(avatarSize)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f))
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = user.nickname,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.92f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            if (user.reason.isNotBlank()) {
                                Text(
                                    text = user.reason,
                                    fontSize = 10.sp,
                                    color = Color.White.copy(alpha = 0.56f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = if (users.isNotEmpty()) "点击任意听众头像即可访问 TA 的主页" else "暂时没有公开的同听用户",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 22.dp)
            )
        }
    }
}

private fun isJapaneseOrCantoneseLyrics(doc: LyricDocument?): Boolean {
    if (doc == null || !doc.hasRomanization) return false
    val sampleLines = doc.lines.take(45)
    if (sampleLines.none { !it.romanizedText.isNullOrBlank() }) return false
    // 1. 日语判定：含平假名或片假名
    if (sampleLines.any { KANA_REGEX.containsMatchIn(it.text) }) return true
    // 2. 粤语判定：含粤语特有高频字或粤拼数字声调（如 nei5 hou2）
    val cantoneseCharHits = sampleLines.count { CANTONESE_CHAR_REGEX.containsMatchIn(it.text) }
    if (cantoneseCharHits >= 2) return true
    val jyutpingHits = sampleLines.count { line ->
        val roma = line.romanizedText ?: return@count false
        JYUTPING_TONE_REGEX.containsMatchIn(roma)
    }
    return jyutpingHits >= 2
}
