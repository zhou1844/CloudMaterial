package com.cloudmusic.md3.feature.recommend

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.cloudmusic.md3.core.designsystem.components.FrostedCard
import com.cloudmusic.md3.core.designsystem.components.ImageCropDialog
import com.cloudmusic.md3.core.designsystem.components.PlaylistCoverCard
import com.cloudmusic.md3.core.designsystem.components.PlaylistLocalSearchBar
import com.cloudmusic.md3.core.designsystem.components.sizedNcmImageUrl
import com.cloudmusic.md3.core.designsystem.components.SectionHeader
import com.cloudmusic.md3.core.designsystem.components.TrackRowItem
import com.cloudmusic.md3.core.designsystem.components.bounceClick
import com.cloudmusic.md3.core.designsystem.theme.LocalAlbumPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RecommendScreen(
    onOpenPlaylist: (Long) -> Unit,
    onOpenDailyRecommend: () -> Unit,
    onNavigateToLogin: () -> Unit,
    onNavigateToRoam: () -> Unit = {},
    viewModel: RecommendViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerController.playerState.collectAsStateWithLifecycle()
    val palette = LocalAlbumPalette.current
    val dayNumber = remember { SimpleDateFormat("dd", Locale.US).format(Date()) }
    val monthText = remember { SimpleDateFormat("MMM", Locale.US).format(Date()).uppercase() }

    Box(modifier = Modifier.fillMaxSize()) {
        // 顶部柔和主题色晕染
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            palette.primaryGlow.copy(alpha = 0.22f),
                            Color.Transparent
                        )
                    )
                )
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(top = 10.dp, bottom = 160.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "为你推荐",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "此刻的音乐灵感与精选歌单",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "刷新",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }

            // 顶部双卡（每日推荐 + 私人漫游）
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FrostedCard(
                        modifier = Modifier
                            .weight(1.35f)
                            .height(142.dp)
                            .bounceClick {
                                if (state.isLoggedIn) onOpenDailyRecommend() else onNavigateToLogin()
                            },
                        shape = RoundedCornerShape(24.dp),
                        accentTint = MaterialTheme.colorScheme.primary
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column {
                                    Text(
                                        text = dayNumber,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = monthText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "播放每日推荐",
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "每日推荐",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = if (state.isLoggedIn) "定制 ${state.dailySongs.size} 首好歌" else "登录解锁专属日推",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    FrostedCard(
                        modifier = Modifier
                            .weight(1f)
                            .height(142.dp)
                            .bounceClick { onNavigateToRoam() },
                        shape = RoundedCornerShape(24.dp),
                        accentTint = MaterialTheme.colorScheme.secondary
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Radio,
                                    contentDescription = "私人漫游",
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Column {
                                Text(
                                    text = "私人漫游",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = "随心邂逅新声",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (state.isLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            // 今日专属推荐单曲
            if (state.dailySongs.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    SectionHeader(
                        title = "今日专属单曲",
                        actionText = "查看全部",
                        onActionClick = onOpenDailyRecommend
                    )
                }
                itemsIndexed(state.dailySongs.take(5), key = { _, t -> "daily_${t.id}" }) { index, track ->
                    TrackRowItem(
                        track = track,
                        isActive = playerState.currentTrack?.id == track.id,
                        onClick = { viewModel.playDailySong(index) }
                    )
                }
            }

            // 推荐歌单横向轮播
            val carouselPlaylists = if (state.recommendPlaylists.isNotEmpty()) {
                state.recommendPlaylists
            } else {
                state.personalizedPlaylists.take(8)
            }
            if (carouselPlaylists.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(10.dp))
                    SectionHeader(
                        title = if (state.recommendPlaylists.isNotEmpty()) "专属雷达歌单" else "宝藏推荐歌单"
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(carouselPlaylists, key = { "car_${it.id}" }) { pl ->
                            PlaylistCoverCard(playlist = pl, onClick = { onOpenPlaylist(pl.id) })
                        }
                    }
                }
            }

            // 新歌速递（未登录亦可播放）
            if (state.newSongs.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(14.dp))
                    SectionHeader(title = "新歌速递", subtitle = "精选热门新发行单曲")
                }
                itemsIndexed(state.newSongs.take(6), key = { _, t -> "new_${t.id}" }) { idx, track ->
                    TrackRowItem(
                        track = track,
                        isActive = playerState.currentTrack?.id == track.id,
                        onClick = { viewModel.playNewSong(idx) }
                    )
                }
            }

            // 底部双列精选歌单
            val gridPlaylists = state.personalizedPlaylists.drop(if (state.recommendPlaylists.isEmpty()) 8 else 0)
            if (gridPlaylists.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(14.dp))
                    SectionHeader(title = "更多精选歌单")
                }
                items(gridPlaylists.chunked(2)) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { pl ->
                            PlaylistCoverCard(
                                playlist = pl,
                                onClick = { onOpenPlaylist(pl.id) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * Unified Playlist Detail Screen with immersive blurred cover backdrop
 * and built-in real-time In-Playlist Search (歌单内搜索).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    onBack: () -> Unit,
    onOpenArtist: (Long) -> Unit = {},
    viewModel: PlaylistDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerController.playerState.collectAsStateWithLifecycle()
    val userCreatedPlaylists by viewModel.userCreatedPlaylists.collectAsStateWithLifecycle()
    val isInTogetherRoom by viewModel.isInTogetherRoom.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    var showSearchBar by remember { mutableStateOf(false) }
    var showFilterBar by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }
    var showDeletePlaylistDialog by remember { mutableStateOf(false) }
    var showCloudUploadSheet by remember { mutableStateOf(false) }
    var showCoverMenuSheet by remember { mutableStateOf(false) }
    var pendingCropCoverUri by remember { mutableStateOf<Uri?>(null) }

    // 外部三个点完整菜单与子弹窗状态
    var activeMoreTrack by remember { mutableStateOf<com.cloudmusic.md3.core.model.Track?>(null) }
    var artistPickerTrack by remember { mutableStateOf<com.cloudmusic.md3.core.model.Track?>(null) }
    var pendingRemoveTrack by remember { mutableStateOf<com.cloudmusic.md3.core.model.Track?>(null) }

    // 长按多选模式与批量操作状态
    var selectionMode by remember { mutableStateOf(false) }
    var selectedTrackIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var playlistPickerMode by remember { mutableStateOf<String?>(null) } // "copy_single", "copy_batch", "move_batch"
    var playlistPickerSingleTrack by remember { mutableStateOf<com.cloudmusic.md3.core.model.Track?>(null) }
    var pendingBatchDelete by remember { mutableStateOf(false) }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedTrackIds = emptySet()
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.selectUploadAudio(uri)
    }

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null && playlistId > 0L) {
            pendingCropCoverUri = uri
        }
    }

    LaunchedEffect(playlistId) {
        when (playlistId) {
            -1L -> viewModel.loadDailyRecommendAsPlaylist()
            -2L -> viewModel.loadCloudDiskAsPlaylist()
            else -> viewModel.loadPlaylist(playlistId)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 低分辨率解码模糊头图（降低 GPU 开销）
        state.detail?.summary?.coverUrl?.takeIf { it.isNotBlank() }?.let { cover ->
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val tinyBlurRequest = remember(cover) {
                coil3.request.ImageRequest.Builder(ctx)
                    .data(cover)
                    .size(120)
                    .build()
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
            ) {
                AsyncImage(
                    model = tinyBlurRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .blur(18.dp)
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.42f),
                                    MaterialTheme.colorScheme.background
                                )
                            )
                        )
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 160.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectionMode) {
                        IconButton(onClick = {
                            selectionMode = false
                            selectedTrackIds = emptySet()
                        }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "退出多选",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = "已选 ${selectedTrackIds.size} 首",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            val allIds = state.filteredTracks.map { it.id }.toSet()
                            selectedTrackIds = if (selectedTrackIds.size == allIds.size && allIds.isNotEmpty()) {
                                emptySet()
                            } else allIds
                        }) {
                            Icon(
                                Icons.Rounded.DoneAll,
                                contentDescription = "全选/取消全选",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "返回",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = state.detail?.summary?.name ?: "歌单详情",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        // 右上角歌单内搜索与筛选入口
                        IconButton(onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) viewModel.updateSearchQuery("")
                        }) {
                            Icon(
                                imageVector = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = "歌单内搜索",
                                tint = if (showSearchBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                            )
                        }
                        // 自建非喜欢歌单：支持设置公开/私密权限与删除歌单
                        val summary = state.detail?.summary
                        val isLikedMusicPl = summary?.isLikedPlaylist == true || summary?.name?.endsWith("喜欢的音乐") == true
                        if (state.isOwnerPlaylist && playlistId > 0L && !isLikedMusicPl) {
                            IconButton(onClick = { showPrivacySheet = true }) {
                                Icon(
                                    imageVector = if (summary?.isPrivate == true) Icons.Rounded.Lock else Icons.Rounded.Public,
                                    contentDescription = "设置歌单公开或私密",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            IconButton(onClick = { showDeletePlaylistDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除歌单",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        IconButton(onClick = { showFilterBar = !showFilterBar }) {
                            Icon(
                                imageVector = Icons.Rounded.FilterList,
                                contentDescription = "歌单筛选与排序",
                                tint = if (showFilterBar || state.filterMode != PlaylistFilterMode.ALL || state.sortMode != PlaylistSortMode.DEFAULT) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                }
                            )
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(
                    visible = showSearchBar,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    PlaylistLocalSearchBar(
                        query = state.searchQuery,
                        onQueryChange = viewModel::updateSearchQuery
                    )
                }
            }

            item {
                AnimatedVisibility(
                    visible = showFilterBar,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PlaylistFilterMode.entries) { mode ->
                                FilterChip(
                                    selected = state.filterMode == mode,
                                    onClick = { viewModel.setFilterMode(mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PlaylistSortMode.entries) { sort ->
                                FilterChip(
                                    selected = state.sortMode == sort,
                                    onClick = { viewModel.setSortMode(sort) },
                                    label = { Text(sort.label) }
                                )
                            }
                        }
                    }
                }
            }

            state.detail?.let { detail ->
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isLikedMusicPlaylist = detail.summary.isLikedPlaylist ||
                            detail.summary.name.endsWith("喜欢的音乐")
                        val canEditCover = state.isOwnerPlaylist && playlistId > 0L && !isLikedMusicPlaylist
                        val hasCover = detail.summary.coverUrl.isNotBlank()
                        Box(
                            modifier = Modifier
                                .size(104.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .then(
                                    if (canEditCover || hasCover) {
                                        Modifier.clickable(enabled = !state.isUpdatingCover) {
                                            showCoverMenuSheet = true
                                        }
                                    } else Modifier
                                )
                        ) {
                            AsyncImage(
                                model = sizedNcmImageUrl(detail.summary.coverUrl, 480),
                                contentDescription = detail.summary.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                            if (playlistId > 0L) {
                                com.cloudmusic.md3.core.designsystem.components.PlaylistPrivacyBadge(
                                    isPrivate = detail.summary.isPrivate,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                )
                            }
                            if (canEditCover) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp)
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.58f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (state.isUpdatingCover) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.CameraAlt,
                                            contentDescription = "更换歌单封面",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = detail.summary.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = buildString {
                                    append("共 ${detail.tracks.size} 首歌曲")
                                    if (detail.summary.creatorName.isNotBlank()) {
                                        append(" · ${detail.summary.creatorName}")
                                    }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { viewModel.playAll() },
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("播放全部", maxLines = 1, softWrap = false)
                                }
                                if (!state.isOwnerPlaylist && !state.isCloudDisk && playlistId > 0L) {
                                    val subscribed = detail.summary.isSubscribed
                                    if (subscribed) {
                                        androidx.compose.material3.FilledTonalButton(
                                            onClick = { viewModel.toggleSubscribePlaylist() },
                                            enabled = !state.isSubscribing,
                                            shape = RoundedCornerShape(999.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                            modifier = Modifier.height(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Favorite,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text("已收藏", maxLines = 1, softWrap = false)
                                        }
                                    } else {
                                        Button(
                                            onClick = { viewModel.toggleSubscribePlaylist() },
                                            enabled = !state.isSubscribing,
                                            shape = RoundedCornerShape(999.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                            modifier = Modifier.height(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.FavoriteBorder,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text("收藏", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.isCloudDisk) {
                    item {
                        CloudDiskQuotaCard(
                            usedBytes = state.cloudUsedBytes,
                            maxBytes = state.cloudMaxBytes
                        )
                    }
                }

                itemsIndexed(state.filteredTracks, key = { _, t -> t.id }) { idx, track ->
                    val isSelected = track.id in selectedTrackIds
                    TrackRowItem(
                        track = track,
                        index = idx,
                        isActive = playerState.currentTrack?.id == track.id,
                        selectionMode = selectionMode,
                        isSelected = isSelected,
                        onClick = {
                            if (selectionMode) {
                                selectedTrackIds = if (isSelected) selectedTrackIds - track.id else selectedTrackIds + track.id
                            } else {
                                viewModel.playFilteredTrack(track)
                            }
                        },
                        onLongClick = {
                            if (!selectionMode) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                selectionMode = true
                                selectedTrackIds = setOf(track.id)
                            }
                        },
                        onMoreClick = { activeMoreTrack = track },
                        modifier = Modifier.animateItem()
                    )
                }
            }

            if (state.isLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            state.errorMessage?.let { msg ->
                item {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
        }

        // 网盘页专属无字上传悬浮球（多选模式下隐藏）
        if (state.isCloudDisk && !selectionMode) {
            FloatingActionButton(
                onClick = {
                    if (!state.isUploadingCloud) showCloudUploadSheet = true
                },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 112.dp)
            ) {
                if (state.isUploadingCloud) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.CloudUpload,
                        contentDescription = "上传单曲至云盘"
                    )
                }
            }
        }

        // 多选模式底部批量操作胶囊栏（等宽图标+文字上下排布，彻底避免按钮挤压变形）
        if (selectionMode) {
            val clipboard = LocalClipboardManager.current
            val selectedTracks = state.filteredTracks.filter { it.id in selectedTrackIds }
            val canDeleteOrRemove = state.isCloudDisk || (state.isOwnerPlaylist && playlistId > 0L)
            val canMove = state.isOwnerPlaylist && playlistId > 0L
            val enabled = selectedTracks.isNotEmpty()
            val activeTint = MaterialTheme.colorScheme.primary
            val disabledTint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.36f)
            val errTint = MaterialTheme.colorScheme.error
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 94.dp, start = 16.dp, end = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = enabled) {
                                val copied = selectedTracks.joinToString("\n") { it.name }
                                clipboard.setText(AnnotatedString(copied))
                                DynamicIslandNotifier.post(
                                    title = if (selectedTracks.size == 1) "已复制歌名" else "已复制 ${selectedTracks.size} 首歌曲名",
                                    subtitle = selectedTracks.first().name,
                                    type = DynamicPillType.SUCCESS,
                                    durationMs = 1800L
                                )
                                selectionMode = false
                                selectedTrackIds = emptySet()
                            }
                            .padding(vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = "复制歌名",
                            tint = if (enabled) activeTint else disabledTint,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "歌名",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (enabled) activeTint else disabledTint,
                            maxLines = 1
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = enabled) { playlistPickerMode = "copy_batch" }
                            .padding(vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = "收藏到歌单",
                            tint = if (enabled) activeTint else disabledTint,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "收藏",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (enabled) activeTint else disabledTint,
                            maxLines = 1
                        )
                    }
                    if (canMove) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = enabled) { playlistPickerMode = "move_batch" }
                                .padding(vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.DriveFileMove,
                                contentDescription = "移动到歌单",
                                tint = if (enabled) activeTint else disabledTint,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "移动",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (enabled) activeTint else disabledTint,
                                maxLines = 1
                            )
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = enabled) {
                                viewModel.batchDownloadTracks(selectedTracks)
                                selectionMode = false
                                selectedTrackIds = emptySet()
                            }
                            .padding(vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = "批量下载",
                            tint = if (enabled) activeTint else disabledTint,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "下载",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (enabled) activeTint else disabledTint,
                            maxLines = 1
                        )
                    }
                    if (canDeleteOrRemove) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = enabled) { pendingBatchDelete = true }
                                .padding(vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = if (state.isCloudDisk) "删除" else "移出",
                                tint = if (enabled) errTint else disabledTint,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = if (state.isCloudDisk) "删除" else "移出",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (enabled) errTint else disabledTint,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    // 自建歌单公开 / 隐私设置胶囊弹窗
    if (showPrivacySheet) {
        ModalBottomSheet(onDismissRequest = { showPrivacySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "歌单隐私设置",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable {
                                showPrivacySheet = false
                                viewModel.updatePlaylistPrivacy(isPrivate = false)
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text("设为公开", style = MaterialTheme.typography.titleSmall)
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable {
                                showPrivacySheet = false
                                viewModel.updatePlaylistPrivacy(isPrivate = true)
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text("设为私密", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }

    if (showDeletePlaylistDialog) {
        val plName = state.detail?.summary?.name ?: "该歌单"
        AlertDialog(
            onDismissRequest = { showDeletePlaylistDialog = false },
            title = { Text("删除歌单") },
            text = { Text("确定要永久删除歌单「$plName」吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeletePlaylistDialog = false
                        viewModel.deleteCurrentPlaylist(onDeleted = onBack)
                    }
                ) {
                    Text("确认删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeletePlaylistDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    // 外部列表三个点（⋮）完整歌曲菜单（纯正 MD3 胶囊风格，与播放页二级菜单统一）
    activeMoreTrack?.let { track ->
        val validArtists = track.artists.filter { it.id > 0L }
        val canManage = state.isCloudDisk || (state.isOwnerPlaylist && playlistId > 0L)
        ModalBottomSheet(onDismissRequest = { activeMoreTrack = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                    Text(
                        text = track.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (track.artistText.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = track.artistText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))

                if (isInTogetherRoom) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable {
                                activeMoreTrack = null
                                viewModel.addTrackToListenTogether(track)
                            }
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.People,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "添加到一起听歌单",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                // 第 1 行：查看歌手 | 添加到歌单
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (validArtists.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable {
                                    activeMoreTrack = null
                                    if (validArtists.size == 1) {
                                        onOpenArtist(validArtists.first().id)
                                    } else {
                                        artistPickerTrack = track
                                    }
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text(
                                text = if (validArtists.size == 1) "歌手主页" else "查看歌手 (${validArtists.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable {
                                activeMoreTrack = null
                                playlistPickerSingleTrack = track
                                playlistPickerMode = "copy_single"
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            text = "添加到歌单",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 第 2 行：下载歌曲 | 保存高清封面
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable {
                                activeMoreTrack = null
                                viewModel.downloadSingleTrack(track)
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            text = "下载歌曲",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable {
                                activeMoreTrack = null
                                viewModel.downloadTrackCover(track)
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            text = "保存封面",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (canManage) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f))
                            .clickable {
                                activeMoreTrack = null
                                pendingRemoveTrack = track
                            }
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (state.isCloudDisk) "从音乐网盘删除" else "移出当前歌单",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }
    }

    // 多歌手选择弹窗（纯正 MD3 胶囊风格）
    artistPickerTrack?.let { track ->
        val validArtists = track.artists.filter { it.id > 0L }
        ModalBottomSheet(onDismissRequest = { artistPickerTrack = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "选择要查看的歌手",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
                validArtists.forEach { artist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable {
                                artistPickerTrack = null
                                onOpenArtist(artist.id)
                            }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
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
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    // 选择目标自建歌单（单首添加 / 批量复制 / 批量移动 — 纯正 MD3 胶囊风格）
    playlistPickerMode?.let { mode ->
        val isMove = mode == "move_batch"
        val targets = userCreatedPlaylists.filter { !isMove || it.id != playlistId }
        ModalBottomSheet(onDismissRequest = { playlistPickerMode = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    text = if (isMove) "移动到歌单" else "复制到歌单",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                )
                if (targets.isEmpty()) {
                    Text(
                        text = "暂无可用的自建歌单（请先登录并同步账户）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp)
                    ) {
                        items(targets, key = { it.id }) { targetPl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable {
                                        playlistPickerMode = null
                                        when (mode) {
                                            "copy_single" -> playlistPickerSingleTrack?.let {
                                                viewModel.batchCopyTracksToPlaylist(targetPl, listOf(it))
                                            }
                                            "copy_batch" -> {
                                                val list = state.filteredTracks.filter { it.id in selectedTrackIds }
                                                viewModel.batchCopyTracksToPlaylist(targetPl, list)
                                                selectionMode = false
                                                selectedTrackIds = emptySet()
                                            }
                                            "move_batch" -> {
                                                val list = state.filteredTracks.filter { it.id in selectedTrackIds }
                                                viewModel.batchMoveTracksToPlaylist(playlistId, targetPl, list)
                                                selectionMode = false
                                                selectedTrackIds = emptySet()
                                            }
                                        }
                                    }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AsyncImage(
                                    model = sizedNcmImageUrl(targetPl.coverUrl, 160),
                                    contentDescription = targetPl.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = targetPl.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${targetPl.trackCount} 首歌曲",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 批量删除云盘歌曲 / 批量移出歌单确认弹窗
    if (pendingBatchDelete) {
        AlertDialog(
            onDismissRequest = { pendingBatchDelete = false },
            title = { Text(if (state.isCloudDisk) "批量删除云盘歌曲" else "批量移出当前歌单") },
            text = {
                Text(
                    if (state.isCloudDisk) {
                        "确定从你的音乐网盘永久删除选中的 ${selectedTrackIds.size} 首歌曲吗？"
                    } else {
                        "确定将选中的 ${selectedTrackIds.size} 首歌曲从当前歌单中移除吗？"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val ids = selectedTrackIds
                    pendingBatchDelete = false
                    selectionMode = false
                    selectedTrackIds = emptySet()
                    if (state.isCloudDisk) {
                        viewModel.batchDeleteCloudTracks(ids)
                    } else {
                        viewModel.batchRemoveTracksFromPlaylist(playlistId, ids)
                    }
                }) {
                    Text(if (state.isCloudDisk) "删除" else "移除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBatchDelete = false }) { Text("取消") }
            }
        )
    }

    if (showCloudUploadSheet && state.isCloudDisk) {
        val draft = state.uploadDraft
        ModalBottomSheet(onDismissRequest = { showCloudUploadSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "上传单曲至音乐网盘",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "为确保账号安全与接口合规，每次仅限上传 1 首音频文件。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // 选择单首音频文件
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { audioPicker.launch(arrayOf("audio/*")) },
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (draft.audioUri == null) "选择音频文件" else "更换音频")
                    }
                    if (draft.audioUri != null) {
                        Text(
                            text = "${draft.audioFileName} (${formatStorageBytes(draft.audioSizeBytes)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Editable metadata auto-filled from MediaMetadataRetriever
                if (draft.audioUri != null) {
                    OutlinedTextField(
                        value = draft.title,
                        onValueChange = { viewModel.updateUploadDraftMeta(it, draft.artist, draft.album) },
                        label = { Text("歌曲名称") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = draft.artist,
                            onValueChange = { viewModel.updateUploadDraftMeta(draft.title, it, draft.album) },
                            label = { Text("歌手") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = draft.album,
                            onValueChange = { viewModel.updateUploadDraftMeta(draft.title, draft.artist, it) },
                            label = { Text("专辑") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {
                        showCloudUploadSheet = false
                        viewModel.submitSingleCloudUpload()
                    },
                    enabled = draft.audioUri != null && !state.isUploadingCloud,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("开始上传单曲")
                }
            }
        }
    }

    // 歌单封面操作菜单（保存高清封面 / 裁剪并更换封面；我喜欢的音乐禁止更换封面）
    if (showCoverMenuSheet) {
        val summary = state.detail?.summary
        val isLikedMusicPlaylist = summary?.isLikedPlaylist == true ||
            summary?.name?.endsWith("喜欢的音乐") == true
        val canEditCover = state.isOwnerPlaylist && playlistId > 0L && !isLikedMusicPlaylist
        val hasCover = !summary?.coverUrl.isNullOrBlank()
        ModalBottomSheet(onDismissRequest = { showCoverMenuSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "歌单封面",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                )
                if (hasCover) {
                    ListItem(
                        leadingContent = { Icon(Icons.Rounded.Download, contentDescription = null) },
                        headlineContent = { Text("保存高清封面到相册") },
                        supportingContent = { Text("保存原图至 Pictures/CloudMaterial") },
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                showCoverMenuSheet = false
                                viewModel.savePlaylistCover()
                            }
                    )
                }
                if (canEditCover) {
                    ListItem(
                        leadingContent = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                        headlineContent = { Text("更换歌单封面") },
                        supportingContent = { Text("从相册选图并裁剪后同步至网易云账户") },
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                showCoverMenuSheet = false
                                coverPicker.launch("image/*")
                            }
                    )
                }
            }
        }
    }

    // 歌单封面交互式正方形裁剪弹窗
    pendingCropCoverUri?.let { uri ->
        ImageCropDialog(
            imageUri = uri,
            title = "裁剪歌单封面",
            circularOverlay = false,
            outputSizePx = 1080,
            onDismiss = { pendingCropCoverUri = null },
            onConfirmCropped = { jpegBytes ->
                pendingCropCoverUri = null
                viewModel.updatePlaylistCoverBytes(playlistId, jpegBytes)
            }
        )
    }

    // 删除云盘歌曲 / 移出歌单确认弹窗
    pendingRemoveTrack?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemoveTrack = null },
            title = {
                Text(if (state.isCloudDisk) "删除云盘歌曲" else "移出当前歌单")
            },
            text = {
                Text(
                    if (state.isCloudDisk) {
                        "确定将《${target.name}》从你的音乐网盘永久删除吗？"
                    } else {
                        "确定将《${target.name}》从当前歌单中移除吗？"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoveTrack = null
                        if (state.isCloudDisk) {
                            viewModel.deleteCloudTrack(target)
                        } else {
                            viewModel.removeTrackFromPlaylist(playlistId, target)
                        }
                    }
                ) {
                    Text(
                        text = if (state.isCloudDisk) "删除" else "移除",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveTrack = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun CloudDiskQuotaCard(
    usedBytes: Long,
    maxBytes: Long
) {
    val ratio = if (maxBytes > 0L) (usedBytes.toFloat() / maxBytes.toFloat()).coerceIn(0f, 1f) else 0f
    FrostedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "音乐网盘容量",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${formatStorageBytes(usedBytes)} / ${formatStorageBytes(maxBytes)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}

private fun formatStorageBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return "%.2f GB".format(gb)
    val mb = bytes / (1024.0 * 1024.0)
    return "%.1f MB".format(mb)
}
