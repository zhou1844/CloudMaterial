package com.cloudmusic.md3.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.cloudmusic.md3.core.designsystem.components.sizedNcmImageUrl
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.designsystem.components.TopDynamicPillHost
import com.cloudmusic.md3.core.designsystem.components.TrackCoverOriginRegistry
import com.cloudmusic.md3.core.designsystem.motion.LocalMotionConfig
import com.cloudmusic.md3.feature.devtools.DevToolsScreen
import com.cloudmusic.md3.feature.discover.DiscoverScreen
import com.cloudmusic.md3.feature.player.FullPlayerScreen
import com.cloudmusic.md3.feature.player.PlayerViewModel
import com.cloudmusic.md3.feature.profile.AlbumDetailScreen
import com.cloudmusic.md3.feature.profile.ArtistDetailScreen
import com.cloudmusic.md3.feature.profile.DownloadsScreen
import com.cloudmusic.md3.feature.profile.ProfileScreen
import com.cloudmusic.md3.feature.profile.SettingsScreen
import com.cloudmusic.md3.feature.profile.UserDetailScreen
import com.cloudmusic.md3.feature.recommend.PlaylistDetailScreen
import com.cloudmusic.md3.feature.recommend.RecommendScreen
import com.cloudmusic.md3.feature.roam.RoamViewModel
import com.cloudmusic.md3.feature.search.RecognizeHistoryScreen
import com.cloudmusic.md3.feature.search.RecognizeScreen
import com.cloudmusic.md3.feature.search.SearchScreen
import com.cloudmusic.md3.navigation.TopLevelDestination

private const val ROUTE_PLAYLIST_DETAIL = "playlist/{playlistId}"
private const val ROUTE_ARTIST_DETAIL = "artist/{artistId}"
private const val ROUTE_ALBUM_DETAIL = "album/{albumId}"
private const val ROUTE_USER_DETAIL = "user/{userId}"
private const val ROUTE_DOWNLOADS = "downloads"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_DEVTOOLS = "devtools"
private const val ROUTE_RECOGNIZE = "recognize"
private const val ROUTE_RECOGNIZE_HISTORY = "recognize_history"

private fun isZoomRoute(route: String?): Boolean =
    route != null && (route.startsWith("playlist/") || route.startsWith("album/"))

@Composable
fun CloudMusicAppRoot(
    playerController: PlayerController,
    openPlayerOnTrackClick: Boolean = true
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentTab = TopLevelDestination.entries.firstOrNull { it.route == currentRoute }
    val showBottomBar = currentTab != null
    val showMiniPlayer = currentRoute != TopLevelDestination.ROAM.route &&
        currentRoute != ROUTE_DEVTOOLS &&
        currentRoute != ROUTE_SETTINGS
    val motion = LocalMotionConfig.current

    var showFullPlayer by remember { mutableStateOf(false) }
    var resetToCoverTick by remember { mutableIntStateOf(0) }
    var playerLaunchOriginRect by remember { mutableStateOf<Rect?>(null) }
    var heroCoverUrl by remember { mutableStateOf<String?>(null) }
    var heroTrackId by remember { mutableStateOf(0L) }
    var isPlayerInLyricsMode by remember { mutableStateOf(false) }
    // 预热 PlayerViewModel，避免首次点击歌曲展开播放页时在动画首帧冷初始化 Hilt 与 Flow
    val sharedPlayerViewModel: PlayerViewModel = hiltViewModel()

    // 非一起听状态下，点击列表歌曲按设置触发封面飞行 + 播放页展开动效
    val latestAutoOpen by rememberUpdatedState(openPlayerOnTrackClick)
    val latestRoute by rememberUpdatedState(currentRoute)
    val latestShowPlayer by rememberUpdatedState(showFullPlayer)
    DisposableEffect(playerController) {
        playerController.onExternalPlayStarted = {
            if (latestAutoOpen && latestRoute != TopLevelDestination.ROAM.route && !latestShowPlayer) {
                playerLaunchOriginRect = TrackCoverOriginRegistry.lastClickedCoverRect
                heroCoverUrl = TrackCoverOriginRegistry.lastClickedCoverUrl
                heroTrackId = TrackCoverOriginRegistry.lastClickedTrackId
                isPlayerInLyricsMode = false
                resetToCoverTick += 1
                showFullPlayer = true
            }
        }
        onDispose {
            playerController.onExternalPlayStarted = null
        }
    }
    var returnToPlayerComments by remember { mutableStateOf(false) }
    var returnOriginEntryId by remember { mutableStateOf<String?>(null) }
    var hasVisitedUserDetail by remember { mutableStateOf(false) }
    var pendingReopenComments by remember { mutableStateOf(false) }

    // 用 NavBackStackEntry 唯一 UUID 判断是否真正回到离开前的原页面（避免「原页面也是歌单」时点进他人歌单模板路由撞车）
    val currentEntryId = backStackEntry?.id
    LaunchedEffect(currentEntryId, currentRoute) {
        if (returnToPlayerComments) {
            if (currentRoute == ROUTE_USER_DETAIL) {
                hasVisitedUserDetail = true
            } else if (hasVisitedUserDetail && currentEntryId != null && currentEntryId == returnOriginEntryId) {
                returnToPlayerComments = false
                returnOriginEntryId = null
                hasVisitedUserDetail = false
                pendingReopenComments = true
                showFullPlayer = true
            }
        }
    }

    fun openPlaylist(playlistId: Long) = navController.navigate("playlist/$playlistId")
    fun openArtist(artistId: Long) = navController.navigate("artist/$artistId")
    fun openAlbum(albumId: Long) = navController.navigate("album/$albumId")
    fun openUser(userId: Long) = navController.navigate("user/$userId")

    fun switchTab(target: TopLevelDestination) {
        navController.navigate(target.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // 统一驱动全屏播放层物理弹簧过渡（进出均采用临界阻尼弹簧，消除线性生硬回弹感）
    val playerTransition = updateTransition(targetState = showFullPlayer, label = "fullPlayerOverlay")
    val expandProgress by playerTransition.animateFloat(
        transitionSpec = {
            if (targetState) {
                spring(dampingRatio = 0.88f, stiffness = 270f, visibilityThreshold = 0.0005f)
            } else {
                spring(dampingRatio = 0.92f, stiffness = 330f, visibilityThreshold = 0.0005f)
            }
        },
        label = "playerCoverExpand"
    ) { shown -> if (shown) 1f else 0f }
    val slideFraction by playerTransition.animateFloat(
        transitionSpec = {
            if (targetState) {
                spring(dampingRatio = 0.88f, stiffness = 280f, visibilityThreshold = 0.0005f)
            } else {
                spring(dampingRatio = 0.94f, stiffness = 360f, visibilityThreshold = 0.0005f)
            }
        },
        label = "playerSlide"
    ) { shown -> if (shown) 0f else 1f }
    val playerScale by playerTransition.animateFloat(
        transitionSpec = {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 320f, visibilityThreshold = 0.0005f)
        },
        label = "playerScale"
    ) { shown -> if (shown) 1f else 0.96f }
    val playerAlpha by playerTransition.animateFloat(
        transitionSpec = {
            if (targetState) tween(motion.duration(220)) else tween(motion.duration(220))
        },
        label = "playerAlpha"
    ) { shown -> if (shown) 1f else 0f }
    val isPlayerOverlayActive = showFullPlayer || playerTransition.currentState

    // 纯正 MD3 根容器
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 底层页面容器：在封面锚点展开播放页时轻微向后景深退让，营造柔和层次感
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (playerLaunchOriginRect != null && isPlayerOverlayActive) {
                            val bgScale = lerp(1f, 0.94f, expandProgress.coerceIn(0f, 1f))
                            scaleX = bgScale
                            scaleY = bgScale
                        } else {
                            scaleX = 1f
                            scaleY = 1f
                        }
                    }
            ) {
                NavHost(
                navController = navController,
                startDestination = TopLevelDestination.RECOMMEND.route,
                enterTransition = {
                    fadeIn(tween(motion.duration(240))) +
                        scaleIn(initialScale = 0.96f, animationSpec = motion.gracefulTween(300))
                },
                exitTransition = {
                    if (isZoomRoute(targetState.destination.route)) {
                        motion.backgroundExitTransition(preferZoom = true)
                    } else {
                        fadeOut(tween(motion.duration(200))) +
                            scaleOut(targetScale = 0.98f, animationSpec = motion.gracefulTween(260))
                    }
                },
                popEnterTransition = {
                    if (isZoomRoute(initialState.destination.route)) {
                        motion.backgroundPopEnterTransition(preferZoom = true)
                    } else {
                        fadeIn(tween(motion.duration(240))) +
                            scaleIn(initialScale = 0.96f, animationSpec = motion.gracefulTween(300))
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                composable(TopLevelDestination.RECOMMEND.route) {
                    RecommendScreen(
                        onOpenPlaylist = ::openPlaylist,
                        onOpenDailyRecommend = { openPlaylist(-1L) },
                        onNavigateToLogin = { switchTab(TopLevelDestination.PROFILE) },
                        onNavigateToRoam = { switchTab(TopLevelDestination.ROAM) }
                    )
                }
                composable(TopLevelDestination.DISCOVER.route) {
                    DiscoverScreen(onOpenPlaylist = ::openPlaylist)
                }
                composable(TopLevelDestination.SEARCH.route) {
                    SearchScreen(
                        onOpenPlaylist = ::openPlaylist,
                        onOpenArtist = ::openArtist,
                        onOpenAlbum = ::openAlbum,
                        onOpenUserProfile = ::openUser,
                        onOpenRecognize = { navController.navigate(ROUTE_RECOGNIZE) }
                    )
                }
                composable(
                    route = ROUTE_RECOGNIZE,
                    enterTransition = { motion.detailEnterTransition(preferZoom = false) },
                    exitTransition = { motion.backgroundExitTransition(preferZoom = false) },
                    popEnterTransition = { motion.backgroundPopEnterTransition(preferZoom = false) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = false) }
                ) {
                    RecognizeScreen(
                        onBack = { navController.popBackStack() },
                        onOpenHistory = { navController.navigate(ROUTE_RECOGNIZE_HISTORY) }
                    )
                }
                composable(
                    route = ROUTE_RECOGNIZE_HISTORY,
                    enterTransition = { motion.detailEnterTransition(preferZoom = false) },
                    exitTransition = { motion.backgroundExitTransition(preferZoom = false) },
                    popEnterTransition = { motion.backgroundPopEnterTransition(preferZoom = false) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = false) }
                ) {
                    RecognizeHistoryScreen(
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(TopLevelDestination.ROAM.route) {
                    val roamViewModel: RoamViewModel = hiltViewModel()
                    val roamState by roamViewModel.uiState.collectAsStateWithLifecycle()
                    val playerState by playerController.playerState.collectAsStateWithLifecycle()

                    LaunchedEffect(roamState.fmTracks.size) {
                        roamViewModel.ensureRoamStartedIfIdle()
                    }

                    val isPlayingRoamTrack = playerState.currentTrack?.id?.let { activeId ->
                        roamState.fmTracks.any { it.id == activeId }
                    } == true

                    if (playerState.hasActiveTrack) {
                        FullPlayerScreen(
                            onDismiss = {},
                            onOpenArtist = ::openArtist,
                            onOpenAlbum = ::openAlbum,
                            onOpenUserProfile = ::openUser,
                            isRoamMode = true,
                            onFmDislike = { roamViewModel.dislikeCurrentTrack() },
                            onFmPrevious = { roamViewModel.previousFmTrack() },
                            canFmPrevious = isPlayingRoamTrack && roamState.canGoPrevious,
                            onFmNext = { roamViewModel.nextFmTrack() }
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                composable(TopLevelDestination.PROFILE.route) {
                    ProfileScreen(
                        onOpenPlaylist = ::openPlaylist,
                        onOpenDailyRecommend = { openPlaylist(-1L) },
                        onOpenCloudDisk = { openPlaylist(-2L) },
                        onOpenDownloads = { navController.navigate(ROUTE_DOWNLOADS) },
                        onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                        onOpenDevTools = { navController.navigate(ROUTE_DEVTOOLS) },
                        onOpenUserProfile = ::openUser,
                        onOpenPlayer = { showFullPlayer = true }
                    )
                }

                composable(
                    route = ROUTE_PLAYLIST_DETAIL,
                    arguments = listOf(navArgument("playlistId") { type = NavType.LongType }),
                    enterTransition = { motion.detailEnterTransition(preferZoom = true) },
                    exitTransition = { motion.backgroundExitTransition(preferZoom = false) },
                    popEnterTransition = { motion.backgroundPopEnterTransition(preferZoom = false) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = true) }
                ) { entry ->
                    val id = entry.arguments?.getLong("playlistId") ?: 0L
                    PlaylistDetailScreen(
                        playlistId = id,
                        onBack = { navController.popBackStack() },
                        onOpenArtist = ::openArtist
                    )
                }

                composable(
                    route = ROUTE_ARTIST_DETAIL,
                    arguments = listOf(navArgument("artistId") { type = NavType.LongType }),
                    enterTransition = { motion.detailEnterTransition(preferZoom = false) },
                    exitTransition = { motion.backgroundExitTransition(preferZoom = true) },
                    popEnterTransition = { motion.backgroundPopEnterTransition(preferZoom = true) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = false) }
                ) { entry ->
                    val id = entry.arguments?.getLong("artistId") ?: 0L
                    ArtistDetailScreen(
                        artistId = id,
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = ::openAlbum
                    )
                }

                composable(
                    route = ROUTE_ALBUM_DETAIL,
                    arguments = listOf(navArgument("albumId") { type = NavType.LongType }),
                    enterTransition = { motion.detailEnterTransition(preferZoom = true) },
                    exitTransition = { motion.backgroundExitTransition(preferZoom = false) },
                    popEnterTransition = { motion.backgroundPopEnterTransition(preferZoom = false) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = true) }
                ) { entry ->
                    val id = entry.arguments?.getLong("albumId") ?: 0L
                    AlbumDetailScreen(albumId = id, onBack = { navController.popBackStack() })
                }

                composable(
                    route = ROUTE_USER_DETAIL,
                    arguments = listOf(navArgument("userId") { type = NavType.LongType }),
                    enterTransition = { motion.detailEnterTransition(preferZoom = false) },
                    exitTransition = { motion.backgroundExitTransition(preferZoom = true) },
                    popEnterTransition = { motion.backgroundPopEnterTransition(preferZoom = true) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = false) }
                ) { entry ->
                    val id = entry.arguments?.getLong("userId") ?: 0L
                    UserDetailScreen(
                        userId = id,
                        onBack = { navController.popBackStack() },
                        onOpenPlaylist = ::openPlaylist
                    )
                }

                composable(
                    route = ROUTE_DOWNLOADS,
                    enterTransition = { motion.detailEnterTransition(preferZoom = false) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = false) }
                ) {
                    DownloadsScreen(onBack = { navController.popBackStack() })
                }

                composable(
                    route = ROUTE_SETTINGS,
                    enterTransition = { motion.detailEnterTransition(preferZoom = false) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = false) }
                ) {
                    SettingsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenDevTools = { navController.navigate(ROUTE_DEVTOOLS) }
                    )
                }

                composable(
                    route = ROUTE_DEVTOOLS,
                    enterTransition = { slideInVertically(motion.sheetSlideSpec) { it / 3 } + fadeIn(tween(motion.duration(220))) },
                    popExitTransition = { slideOutVertically(motion.sheetSlideSpec) { it / 3 } + fadeOut(tween(motion.duration(180))) }
                ) {
                    DevToolsScreen(onBack = { navController.popBackStack() })
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showMiniPlayer) {
                    FloatingMiniPlayerBar(
                        playerController = playerController,
                        onOpenFullPlayer = {
                            playerLaunchOriginRect = null
                            showFullPlayer = true
                        }
                    )
                }
                if (showBottomBar) {
                    FloatingGlassBottomBar(
                        current = currentTab!!,
                        onSelect = ::switchTab
                    )
                }
            }
            }

            // 封面锚点展开时的柔和暗角遮罩，退出时优先淡出照亮底层列表
            val useHeroCoverFlight = playerLaunchOriginRect != null && !isPlayerInLyricsMode
            val isHeroFlying = useHeroCoverFlight && playerTransition.isRunning

            if (useHeroCoverFlight && isPlayerOverlayActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = expandProgress.coerceIn(0f, 1f)
                            alpha = p * p * 0.45f
                        }
                        .background(Color.Black)
                )
            }

            // 预热常驻全屏播放层：非封面组件从外部列表区域温和展开与溶现，封面由独立飞行层精准落位
            val contentMorphShape = remember { RoundedCornerShape(28.dp) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val origin = playerLaunchOriginRect
                        if (useHeroCoverFlight && origin != null && size.width > 0f && size.height > 0f) {
                            val p = expandProgress.coerceIn(0f, 1f)
                            val isExpanding = showFullPlayer
                            // 非封面区域从点击行纵坐标附近轻微浮起并优雅展开（0.90 -> 1.0），避免整页挤进小缩略图
                            val originCenterY = (origin.top + origin.bottom) * 0.5f
                            val rowShiftY = ((originCenterY - size.height * 0.5f) * 0.22f)
                                .coerceIn(-120.dp.toPx(), 120.dp.toPx())
                            val curScale = lerp(0.90f, 1f, p)
                            scaleX = curScale
                            scaleY = curScale
                            translationX = 0f
                            translationY = lerp(rowShiftY, 0f, p)
                            val alphaT = if (isExpanding) {
                                ((p - 0.06f) / 0.52f).coerceIn(0f, 1f)
                            } else {
                                ((p - 0.18f) / 0.52f).coerceIn(0f, 1f)
                            }
                            alpha = alphaT * alphaT * (3f - 2f * alphaT)
                            shape = contentMorphShape
                            clip = p < 0.97f
                        } else {
                            translationX = 0f
                            translationY = size.height * slideFraction
                            scaleX = playerScale
                            scaleY = playerScale
                            alpha = playerAlpha
                            clip = false
                        }
                        compositingStrategy = if (playerTransition.isRunning) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                    }
            ) {
                FullPlayerScreen(
                    onDismiss = {
                        if (isPlayerInLyricsMode) {
                            playerLaunchOriginRect = null
                        }
                        showFullPlayer = false
                    },
                    onOpenArtist = ::openArtist,
                    onOpenAlbum = ::openAlbum,
                    onOpenUserProfile = ::openUser,
                    onOpenUserProfileFromComments = { uid ->
                        returnOriginEntryId = backStackEntry?.id
                        hasVisitedUserDetail = false
                        returnToPlayerComments = true
                        playerLaunchOriginRect = null
                        showFullPlayer = false
                        openUser(uid)
                    },
                    initialOpenComments = pendingReopenComments,
                    onConsumeInitialOpenComments = { pendingReopenComments = false },
                    resetToCoverTick = resetToCoverTick,
                    isVisible = showFullPlayer,
                    isActiveOverlay = isPlayerOverlayActive,
                    freezeHighFreqTicks = playerTransition.isRunning,
                    hideMainCoverForHero = isHeroFlying,
                    onLyricsModeChanged = { inLyrics -> isPlayerInLyricsMode = inLyrics },
                    viewModel = sharedPlayerViewModel
                )
            }

            // 独立共享封面飞行层：外部 48dp 预览图沿物理弹簧弧线直接飞抵并无缝衔接播放页大封面
            if (isHeroFlying && playerLaunchOriginRect != null) {
                val origin = playerLaunchOriginRect!!
                val heroCtx = LocalContext.current
                val density = LocalDensity.current
                val currentTrack = sharedPlayerViewModel.playerState.value.currentTrack
                val displayCoverUrl = currentTrack?.coverUrl ?: heroCoverUrl
                val displayTrackId = currentTrack?.id ?: heroTrackId
                val targetRect = TrackCoverOriginRegistry.playerCoverTargetRect
                val heroImageRequest = remember(displayTrackId, displayCoverUrl) {
                    val url = sizedNcmImageUrl(displayCoverUrl, 720) ?: displayCoverUrl
                    val key = "player_cover_${displayTrackId}_hd"
                    ImageRequest.Builder(heroCtx)
                        .data(url)
                        .memoryCacheKey(key)
                        .placeholderMemoryCacheKey(key)
                        .crossfade(false)
                        .build()
                }
                val baseCoverSizeDp = remember(targetRect, density) {
                    if (targetRect != null && targetRect.width > 0f) {
                        with(density) { targetRect.width.toDp() }
                    } else {
                        310.dp
                    }
                }
                val heroClipShape = remember { RoundedCornerShape(28.dp) }

                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = heroImageRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(baseCoverSizeDp)
                            .graphicsLayer {
                                val p = expandProgress.coerceIn(0f, 1f)
                                val isExpanding = showFullPlayer
                                val screenW = heroCtx.resources.displayMetrics.widthPixels.toFloat()
                                val screenH = heroCtx.resources.displayMetrics.heightPixels.toFloat()
                                val dstRect = targetRect ?: run {
                                    val side = (screenW - 44.dp.toPx()) * 0.84f
                                    val l = (screenW - side) * 0.5f
                                    val t = screenH * 0.165f
                                    Rect(l, t, l + side, t + side)
                                }
                                val dstCenterX = (dstRect.left + dstRect.right) * 0.5f
                                val dstCenterY = (dstRect.top + dstRect.bottom) * 0.5f
                                val srcCenterX = (origin.left + origin.right) * 0.5f
                                val srcCenterY = (origin.top + origin.bottom) * 0.5f
                                val startScale = (origin.width / size.width.coerceAtLeast(1f)).coerceIn(0.10f, 0.45f)
                                val endScale = (dstRect.width / size.width.coerceAtLeast(1f)).coerceIn(0.8f, 1.25f)

                                val curScale = lerp(startScale, endScale, p)
                                // 柔和弧线：展开时横向微超前，收起时纵向微超前
                                val txP = if (isExpanding) (p * 1.12f).coerceIn(0f, 1f) else (p * p * 0.30f + p * 0.70f)
                                val tyP = if (isExpanding) p else (p * 1.10f).coerceIn(0f, 1f)
                                val curCenterX = lerp(srcCenterX, dstCenterX, txP)
                                val curCenterY = lerp(srcCenterY, dstCenterY, tyP)

                                scaleX = curScale
                                scaleY = curScale
                                translationX = curCenterX - size.width * 0.5f
                                translationY = curCenterY - size.height * 0.5f
                                // 飞行中段轻盈浮起投影，落位时自然贴合
                                val liftArc = kotlin.math.sin(p * kotlin.math.PI).toFloat().coerceIn(0f, 1f)
                                shadowElevation = (4.dp.toPx() + 24.dp.toPx() * liftArc)
                                shape = heroClipShape
                                clip = true
                                alpha = if (isExpanding) 1f else (p * 6f).coerceIn(0f, 1f)
                            }
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                }
            }

            // 全局顶部灵动岛提示浮层
            TopDynamicPillHost(modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}
