package com.cloudmusic.md3.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    // 预热 PlayerViewModel，避免首次点击歌曲展开播放页时在动画首帧冷初始化 Hilt 与 Flow
    val sharedPlayerViewModel: PlayerViewModel = hiltViewModel()

    // 非一起听状态下，点击列表歌曲按设置从封面位置平滑展开全屏播放页
    val latestAutoOpen by rememberUpdatedState(openPlayerOnTrackClick)
    val latestRoute by rememberUpdatedState(currentRoute)
    val latestShowPlayer by rememberUpdatedState(showFullPlayer)
    DisposableEffect(playerController) {
        playerController.onExternalPlayStarted = {
            if (latestAutoOpen && latestRoute != TopLevelDestination.ROAM.route && !latestShowPlayer) {
                playerLaunchOriginRect = TrackCoverOriginRegistry.lastClickedCoverRect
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

    // 纯正 MD3 根容器
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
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

            // 预热常驻全屏播放层：点击歌曲时从封面缩略图锚点平滑绽放展开，点击迷你歌栏时维持底部滑入
            val playerTransition = updateTransition(targetState = showFullPlayer, label = "fullPlayerOverlay")
            val launchEasing = remember { CubicBezierEasing(0.18f, 0.96f, 0.24f, 1.0f) }
            val expandProgress by playerTransition.animateFloat(
                transitionSpec = {
                    if (targetState) tween(430, easing = launchEasing)
                    else tween(320, easing = launchEasing)
                },
                label = "playerCoverExpand"
            ) { shown -> if (shown) 1f else 0f }
            val slideFraction by playerTransition.animateFloat(
                transitionSpec = { motion.gracefulTween(420) },
                label = "playerSlide"
            ) { shown -> if (shown) 0f else 1f }
            val playerScale by playerTransition.animateFloat(
                transitionSpec = {
                    if (targetState) motion.gracefulTween(320) else motion.gracefulTween(260)
                },
                label = "playerScale"
            ) { shown -> if (shown) 1f else 0.96f }
            val playerAlpha by playerTransition.animateFloat(
                transitionSpec = {
                    if (targetState) tween(motion.duration(240)) else tween(motion.duration(200))
                },
                label = "playerAlpha"
            ) { shown -> if (shown) 1f else 0f }
            val isPlayerOverlayActive = showFullPlayer || playerTransition.currentState

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val origin = playerLaunchOriginRect
                        if (origin != null && size.width > 0f && size.height > 0f) {
                            val p = expandProgress.coerceIn(0f, 1f)
                            val startScale = (origin.width / size.width).coerceIn(0.10f, 0.35f)
                            val curScale = lerp(startScale, 1f, p)
                            val originCenterX = (origin.left + origin.right) * 0.5f
                            val originCenterY = (origin.top + origin.bottom) * 0.5f
                            scaleX = curScale
                            scaleY = curScale
                            translationX = lerp(originCenterX - size.width * 0.5f, 0f, p)
                            translationY = lerp(originCenterY - size.height * 0.5f, 0f, p)
                            alpha = (p * 3.5f).coerceIn(0f, 1f)
                            val cornerPx = lerp(44.dp.toPx(), 0f, p)
                            shape = RoundedCornerShape(cornerPx)
                            clip = p < 0.995f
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
                    onDismiss = { showFullPlayer = false },
                    onOpenArtist = ::openArtist,
                    onOpenAlbum = ::openAlbum,
                    onOpenUserProfile = ::openUser,
                    onOpenUserProfileFromComments = { uid ->
                        returnOriginEntryId = backStackEntry?.id
                        hasVisitedUserDetail = false
                        returnToPlayerComments = true
                        showFullPlayer = false
                        openUser(uid)
                    },
                    initialOpenComments = pendingReopenComments,
                    onConsumeInitialOpenComments = { pendingReopenComments = false },
                    resetToCoverTick = resetToCoverTick,
                    isVisible = showFullPlayer,
                    isActiveOverlay = isPlayerOverlayActive,
                    viewModel = sharedPlayerViewModel
                )
            }

            // 全局顶部灵动岛提示浮层
            TopDynamicPillHost(modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}
