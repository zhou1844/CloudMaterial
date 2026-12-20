package com.cloudmusic.md3.feature.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.designsystem.components.FrostedCard
import com.cloudmusic.md3.core.designsystem.components.SectionHeader
import com.cloudmusic.md3.core.designsystem.components.TrackRowItem
import com.cloudmusic.md3.core.designsystem.components.VipBadgePill
import com.cloudmusic.md3.core.model.AlbumDetail
import com.cloudmusic.md3.core.model.AlbumRef
import com.cloudmusic.md3.core.model.ArtistDetail
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.UserProfile
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ArtistDetailViewModel @Inject constructor(
    private val ncmClient: NcmClient,
    val playerController: PlayerController
) : ViewModel() {
    private val _detail = MutableStateFlow<ArtistDetail?>(null)
    val detail: StateFlow<ArtistDetail?> = _detail.asStateFlow()

    private val _albums = MutableStateFlow<List<AlbumRef>>(emptyList())
    val albums: StateFlow<List<AlbumRef>> = _albums.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun load(artistId: Long) {
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            val detailDef = async { runCatching { ncmClient.account.fetchArtistDetail(artistId) } }
            val albumsDef = async { runCatching { ncmClient.account.fetchArtistAlbums(artistId) }.getOrDefault(emptyList()) }
            detailDef.await()
                .onSuccess { _detail.value = it }
                .onFailure { _errorMessage.value = it.message ?: "歌手信息加载失败" }
            _albums.value = albumsDef.await()
            _isLoading.value = false
        }
    }

    fun playHotTrack(index: Int) {
        val list = _detail.value?.hotTracks.orEmpty()
        if (list.isNotEmpty()) playerController.playTracks(list, index)
    }
}

@Composable
fun ArtistDetailScreen(
    artistId: Long,
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit = {},
    viewModel: ArtistDetailViewModel = hiltViewModel()
) {
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val playerState by viewModel.playerController.playerState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(artistId) { viewModel.load(artistId) }

    Box(modifier = Modifier.fillMaxSize()) {
        detail?.avatarUrl?.takeIf { it.isNotBlank() }?.let { pic ->
            Box(modifier = Modifier.fillMaxWidth().height(260.dp)) {
                AsyncImage(
                    model = pic,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize().blur(28.dp)
                )
                Box(
                    modifier = Modifier.matchParentSize().background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), MaterialTheme.colorScheme.background))
                    )
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 160.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                    Text(detail?.name ?: "歌手主页", style = MaterialTheme.typography.titleLarge)
                }
            }

            if (isLoading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (detail == null) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(errorMessage ?: "暂时无法获取该歌手信息", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { viewModel.load(artistId) }) { Text("重新加载") }
                    }
                }
            } else detail?.let { artist ->
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = artist.avatarUrl,
                            contentDescription = artist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(84.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(artist.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "单曲 ${artist.musicCount} · 专辑 ${artist.albumCount.coerceAtLeast(albums.size)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            if (artist.hotTracks.isNotEmpty()) {
                                Button(onClick = { viewModel.playHotTrack(0) }, shape = RoundedCornerShape(999.dp)) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("播放热门歌曲")
                                }
                            }
                        }
                    }
                    if (artist.briefDesc.isNotBlank()) {
                        var bioExpanded by remember(artist.id) { mutableStateOf(false) }
                        var bioHasOverflow by remember(artist.id) { mutableStateOf(false) }
                        val canExpand = bioHasOverflow || bioExpanded
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .then(if (canExpand) Modifier.clickable { bioExpanded = !bioExpanded } else Modifier)
                                .animateContentSize()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = artist.briefDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (bioExpanded) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                                onTextLayout = { result ->
                                    if (!bioExpanded) {
                                        bioHasOverflow = result.hasVisualOverflow
                                    }
                                }
                            )
                            if (canExpand) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (bioExpanded) "收起简介 ⌃" else "展开全部简介 ⌄",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    // 纯正 MD3 滑行指示胶囊分段切换（热门单曲 / 专辑）
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(4.dp)
                    ) {
                        val halfWidth = maxWidth / 2
                        val indicatorOffset by animateDpAsState(
                            targetValue = if (selectedTab == 0) 0.dp else halfWidth,
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
                            label = "artistTabIndicator"
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = indicatorOffset)
                                .width(halfWidth)
                                .height(40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                        )
                        Row(modifier = Modifier.fillMaxWidth()) {
                            val tabs = listOf("热门单曲 (${artist.hotTracks.size})", "专辑 (${albums.size})")
                            tabs.forEachIndexed { idx, label ->
                                val selected = selectedTab == idx
                                val textColor by animateColorAsState(
                                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(200),
                                    label = "artistTabText"
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { selectedTab = idx },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = textColor
                                    )
                                }
                            }
                        }
                    }
                }

                // 热门单曲 / 专辑内容左右滑动切换动效
                item(key = "artist_tab_content") {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = 380f)) { it / 3 * dir } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(180)) { -it / 4 * dir } + fadeOut(tween(150)))
                        },
                        label = "artistContentSwitch"
                    ) { tab ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (tab == 0) {
                                if (artist.hotTracks.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                        Text("该歌手暂无可展示的热门单曲", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    artist.hotTracks.forEachIndexed { idx, track ->
                                        TrackRowItem(
                                            track = track,
                                            index = idx,
                                            isActive = playerState.currentTrack?.id == track.id,
                                            onClick = { viewModel.playHotTrack(idx) }
                                        )
                                    }
                                }
                            } else {
                                if (albums.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                        Text("该歌手暂无专辑数据", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    albums.forEach { album ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onOpenAlbum(album.id) }
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            AsyncImage(
                                                model = album.coverUrl,
                                                contentDescription = album.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(58.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(album.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(artist.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@HiltViewModel
class AlbumDetailViewModel @Inject constructor(
    private val ncmClient: NcmClient,
    val playerController: PlayerController
) : ViewModel() {
    private val _detail = MutableStateFlow<AlbumDetail?>(null)
    val detail: StateFlow<AlbumDetail?> = _detail.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    fun load(albumId: Long) {
        viewModelScope.launch {
            _isLoading.value = true
            runCatching { ncmClient.account.fetchAlbumDetail(albumId) }
                .onSuccess { _detail.value = it }
            _isLoading.value = false
        }
    }

    fun playTrack(index: Int) {
        val list = _detail.value?.tracks.orEmpty()
        if (list.isNotEmpty()) playerController.playTracks(list, index)
    }
}

@Composable
fun AlbumDetailScreen(
    albumId: Long,
    onBack: () -> Unit,
    viewModel: AlbumDetailViewModel = hiltViewModel()
) {
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val playerState by viewModel.playerController.playerState.collectAsStateWithLifecycle()

    LaunchedEffect(albumId) { viewModel.load(albumId) }

    Box(modifier = Modifier.fillMaxSize()) {
        detail?.coverUrl?.takeIf { it.isNotBlank() }?.let { cover ->
            Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize().blur(30.dp)
                )
                Box(
                    modifier = Modifier.matchParentSize().background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.42f), MaterialTheme.colorScheme.background))
                    )
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 160.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                    Text(detail?.name ?: "专辑详情", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (isLoading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else detail?.let { album ->
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = album.coverUrl,
                            contentDescription = album.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(104.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(album.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${album.artistName} · 共 ${album.tracks.size} 首",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = { viewModel.playTrack(0) }, shape = RoundedCornerShape(999.dp)) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("播放专辑")
                            }
                        }
                    }
                }
                itemsIndexed(album.tracks, key = { _, t -> t.id }) { idx, track ->
                    TrackRowItem(
                        track = track,
                        index = idx,
                        isActive = playerState.currentTrack?.id == track.id,
                        onClick = { viewModel.playTrack(idx) }
                    )
                }
            }
        }
    }
}

@HiltViewModel
class UserDetailViewModel @Inject constructor(
    private val ncmClient: NcmClient
) : ViewModel() {
    private val _profile = MutableStateFlow<UserProfile?>(null)
    val profile: StateFlow<UserProfile?> = _profile.asStateFlow()

    private val _playlists = MutableStateFlow<List<PlaylistSummary>>(emptyList())
    val playlists: StateFlow<List<PlaylistSummary>> = _playlists.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    fun load(userId: Long) {
        viewModelScope.launch {
            _isLoading.value = true
            val pDef = async { runCatching { ncmClient.account.fetchUserProfileById(userId) }.getOrNull() }
            val plDef = async { runCatching { ncmClient.account.fetchUserPlaylists(userId, limit = 50) }.getOrDefault(emptyList()) }
            _profile.value = pDef.await()
            _playlists.value = plDef.await()
            _isLoading.value = false
        }
    }
}

@Composable
fun UserDetailScreen(
    userId: Long,
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    viewModel: UserDetailViewModel = hiltViewModel()
) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()

    LaunchedEffect(userId) { viewModel.load(userId) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 160.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
                Text(profile?.nickname ?: "用户主页", style = MaterialTheme.typography.titleLarge)
            }
        }

        if (isLoading) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else profile?.let { user ->
            item {
                FrostedCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = user.avatarUrl,
                                contentDescription = user.nickname,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(66.dp).clip(CircleShape)
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = user.nickname,
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (user.vip.isVip) {
                                        Spacer(Modifier.width(8.dp))
                                        VipBadgePill(text = user.vip.badgeText, vipLevel = user.vip.redVipLevel)
                                    }
                                }
                                Text(
                                    user.signature.ifBlank { "Lv.${user.level} · 关注 ${user.follows} · 粉丝 ${user.followeds}" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${user.follows}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("关注", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${user.followeds}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("粉丝", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Lv.${user.level}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("等级", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            if (playlists.isNotEmpty()) {
                item {
                    SectionHeader(title = "TA 的歌单 (${playlists.size})")
                }
                items(playlists, key = { it.id }) { pl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPlaylist(pl.id) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = pl.coverUrl,
                            contentDescription = pl.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(14.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${pl.trackCount} 首", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
