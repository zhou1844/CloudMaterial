package com.cloudmusic.md3.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.cloudmusic.md3.core.designsystem.components.AmbientCoverBackground
import com.cloudmusic.md3.core.designsystem.components.Md3MusicProgressBar
import com.cloudmusic.md3.core.designsystem.components.QualityBadgePill
import com.cloudmusic.md3.core.designsystem.components.sizedNcmImageUrl
import com.cloudmusic.md3.core.designsystem.theme.LocalAlbumPalette
import com.cloudmusic.md3.core.model.ChorusSegment
import com.cloudmusic.md3.core.model.LyricDocument
import com.cloudmusic.md3.core.model.LyricLine
import com.cloudmusic.md3.core.model.PlayMode

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerScreen(
    onDismiss: () -> Unit,
    onOpenArtist: (Long) -> Unit = {},
    onOpenUserProfile: (Long) -> Unit = {},
    isRoamMode: Boolean = false,
    onFmDislike: (() -> Unit)? = null,
    onFmNext: (() -> Unit)? = null,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val likedIds by viewModel.likedTrackIds.collectAsStateWithLifecycle()
    val effectConfig by viewModel.audioEffectConfig.collectAsStateWithLifecycle()
    val customPresets by viewModel.customEqPresets.collectAsStateWithLifecycle()
    val commentState by viewModel.commentState.collectAsStateWithLifecycle()
    val floorState by viewModel.floorState.collectAsStateWithLifecycle()
    val artistAvatars by viewModel.artistAvatars.collectAsStateWithLifecycle()
    val toastMsg by viewModel.toastMessage.collectAsStateWithLifecycle()
    val userPrefs by viewModel.preferences.collectAsStateWithLifecycle()

    BackHandler(enabled = !isRoamMode, onBack = onDismiss)

    val palette = LocalAlbumPalette.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coverPlayScale by animateFloatAsState(
        targetValue = if (playerState.isPlaying) 1.0f else 0.90f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 320f),
        label = "coverPlayScale"
    )

    // Same-screen cover <-> top-left persistent cover + lyrics toggle
    var showLyrics by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var showSecondaryMenuSheet by remember { mutableStateOf(false) }
    var showEqSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showArtistPicker by remember { mutableStateOf(false) }

    val track = playerState.currentTrack
    val isLiked = track != null && (likedIds.contains(track.id) || track.isLiked)

    LaunchedEffect(toastMsg) {
        if (!toastMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(toastMsg!!)
            viewModel.consumeToast()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.deepBackdrop)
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
                // Top Bar (Dismiss or Roam Title + Quality Badge + Secondary Menu)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showQualitySheet = true }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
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

                // Center Stage: SharedTransitionLayout morphing between Dominant Cover <-> Top-Left Persistent Cover + Lyrics
                // Fix #5: Only tapping the album cover toggles lyrics (no accidental blank-space jumps!)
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
                            // Dominant Cover Mode — tapping cover or any blank space enters Lyrics cleanly without seeking
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { showLyrics = true },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                AsyncImage(
                                    model = sizedNcmImageUrl(track.coverUrl, 1080),
                                    contentDescription = track.name,
                                    contentScale = ContentScale.Crop,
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
                                Spacer(Modifier.height(22.dp))
                                Text(
                                    text = track.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = track.artistText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = track.artists.any { it.id > 0L }) {
                                            val validArtists = track.artists.filter { it.id > 0L }
                                            if (validArtists.size == 1) {
                                                onDismiss()
                                                onOpenArtist(validArtists.first().id)
                                            } else if (validArtists.size > 1) {
                                                showArtistPicker = true
                                            }
                                        }
                                )
                            }
                        } else {
                            // Top-Left Persistent Cover + Synchronized Lyrics Mode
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
                                        model = sizedNcmImageUrl(track.coverUrl, 360),
                                        contentDescription = track.name,
                                        contentScale = ContentScale.Crop,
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
                                    // Inline Lyric Display Toggles: Romanization (音) & Translation (译)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        LyricTogglePill(
                                            label = "音",
                                            active = userPrefs.showRomanizedLyrics,
                                            available = lyrics?.hasRomanization == true,
                                            onClick = { viewModel.toggleRomanizedLyrics() }
                                        )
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
                                SynchronizedLyricsView(
                                    lyricDocument = lyrics,
                                    positionMs = playerState.positionMs,
                                    showRomanized = userPrefs.showRomanizedLyrics,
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
                    IconButton(onClick = { viewModel.toggleAccountLike() }) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "账户喜欢",
                            tint = if (isLiked) Color(0xFFFF4D6D) else Color.White
                        )
                    }
                    IconButton(onClick = { viewModel.downloadCurrentTrack() }) {
                        Icon(Icons.Rounded.Download, contentDescription = "下载歌曲", tint = Color.White)
                    }
                    IconButton(onClick = {
                        viewModel.loadComments()
                        showCommentsSheet = true
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.Comment, contentDescription = "歌曲评论", tint = Color.White)
                    }
                    IconButton(onClick = { showQualitySheet = true }) {
                        Text(
                            text = playerState.preferredQuality.shortBadge,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = { showEqSheet = true }) {
                        Icon(
                            Icons.Rounded.Equalizer,
                            contentDescription = "音效均衡器",
                            tint = if (effectConfig.enabled) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                }

                // Customizable MD3 Progress Bar with Chorus (高潮点) Highlight Overlay
                ChorusProgressSection(
                    positionMs = playerState.positionMs,
                    durationMs = playerState.durationMs,
                    isPlaying = playerState.isPlaying,
                    progressBarStyleName = userPrefs.progressBarStyle.name,
                    chorusSegments = playerState.chorusSegments,
                    onSeek = { viewModel.playerController.seekTo(it) }
                )

                Spacer(Modifier.height(6.dp))

                // Primary Transport Controls: PlayMode(or FM Trash) / Prev / Play-Pause / Next / Queue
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
                    IconButton(onClick = { viewModel.playerController.skipPrevious() }) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一曲", tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                    FilledIconButton(
                        onClick = { viewModel.playerController.togglePlayPause() },
                        shape = CircleShape,
                        modifier = Modifier.size(66.dp)
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playerState.isPlaying) "暂停" else "播放",
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    IconButton(onClick = { if (isRoamMode && onFmNext != null) onFmNext() else viewModel.playerController.skipNext() }) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "下一曲", tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                    IconButton(onClick = { showQueueSheet = true }) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "播放队列", tint = Color.White)
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        )
    }

    // Quality Picker Sheet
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

    // Comments + In-App Posting Sheet (immune to accidental downward-swipe dismissal #6)
    if (showCommentsSheet) {
        val commentSheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { target -> target != SheetValue.Hidden }
        )
        ModalBottomSheet(
            sheetState = commentSheetState,
            dragHandle = null,
            onDismissRequest = {
                viewModel.closeFloorReplies()
                showCommentsSheet = false
            }
        ) {
            if (floorState.parentComment != null) {
                FloorRepliesSheetContent(
                    state = floorState,
                    onBack = { viewModel.closeFloorReplies() },
                    onCloseAll = {
                        viewModel.closeFloorReplies()
                        showCommentsSheet = false
                    },
                    onLoadMore = { viewModel.loadMoreFloorReplies() },
                    onLikeReply = { viewModel.toggleFloorReplyLike(it) },
                    onOpenAuthorProfile = { uid ->
                        viewModel.closeFloorReplies()
                        showCommentsSheet = false
                        onDismiss()
                        onOpenUserProfile(uid)
                    },
                    onSubmitReply = { text ->
                        viewModel.setReplyTarget(floorState.parentComment)
                        viewModel.submitComment(text)
                    }
                )
            } else {
                CommentsSheetContent(
                    state = commentState,
                    onClose = { showCommentsSheet = false },
                    onSortChange = { viewModel.loadComments(it) },
                    onLoadMore = { viewModel.loadMoreComments() },
                    onLikeComment = { viewModel.toggleCommentLike(it) },
                    onReplyClick = { viewModel.setReplyTarget(it) },
                    onClearReply = { viewModel.setReplyTarget(null) },
                    onOpenFloorReplies = { viewModel.openFloorReplies(it) },
                    onOpenAuthorProfile = { uid ->
                        showCommentsSheet = false
                        onDismiss()
                        onOpenUserProfile(uid)
                    },
                    onSubmit = { viewModel.submitComment(it) }
                )
            }
        }
    }

    // Multi-Artist Picker Sheet with real artist avatars (#2)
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

    // Secondary Utility Menu (Artist Profile, Download Cover, Tune EQ, Download Song)
    if (showSecondaryMenuSheet) {
        ModalBottomSheet(onDismissRequest = { showSecondaryMenuSheet = false }) {
            SecondaryMenuSheetContent(
                track = track,
                onOpenArtist = { artistId ->
                    showSecondaryMenuSheet = false
                    onDismiss()
                    onOpenArtist(artistId)
                },
                onOpenArtistPicker = {
                    showSecondaryMenuSheet = false
                    showArtistPicker = true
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

    // 10-Band Equalizer & Presets Sheet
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

    // Queue Sheet
    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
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
                    // Romanization / Cantonese pronunciation above main lyric line (like Apple Music / Kumone)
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

                    // Main lyric line with per-character karaoke illumination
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

                    // Translation below main lyric line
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

/**
 * Builds an AnnotatedString illuminating each character/word smoothly as [positionMs] passes through it.
 */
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
