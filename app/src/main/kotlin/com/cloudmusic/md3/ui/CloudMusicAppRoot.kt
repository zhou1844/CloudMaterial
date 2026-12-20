package com.cloudmusic.md3.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.withFrameNanos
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
import com.cloudmusic.md3.feature.player.CommentsSheetContent
import com.cloudmusic.md3.feature.player.FullPlayerScreen
import com.cloudmusic.md3.feature.player.PlayerViewModel
import com.cloudmusic.md3.feature.profile.AccountManagerScreen
import com.cloudmusic.md3.feature.profile.AlbumDetailScreen
import com.cloudmusic.md3.feature.profile.ArtistDetailScreen
import com.cloudmusic.md3.feature.profile.DownloadsScreen
import com.cloudmusic.md3.feature.profile.MessagesScreen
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
private const val ROUTE_ACCOUNT_MANAGER = "account_manager"
private const val ROUTE_MESSAGES = "messages"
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
    var lastActiveTab by remember { mutableStateOf(TopLevelDestination.RECOMMEND) }
    if (currentTab != null) {
        lastActiveTab = currentTab
    }
    val showBottomBar = currentTab != null
    val showMiniPlayer = currentRoute != TopLevelDestination.ROAM.route &&
        currentRoute != ROUTE_DEVTOOLS &&
        currentRoute != ROUTE_SETTINGS &&
        currentRoute != ROUTE_ACCOUNT_MANAGER &&
        currentRoute != ROUTE_MESSAGES
    val motion = LocalMotionConfig.current

    var showFullPlayer by remember { mutableStateOf(false) }
    var showMessageCommentsSheet by remember { mutableStateOf(false) }
    var snapFullPlayerInstantly by remember { mutableStateOf(false) }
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
                snapFullPlayerInstantly = false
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
                // 等他人主页首帧不透明背景完成上屏后再瞬时隐藏播放层，彻底杜绝闪现底层歌单页
                if (showFullPlayer) {
                    withFrameNanos { }
                    snapFullPlayerInstantly = true
                    showFullPlayer = false
                }
            } else if (hasVisitedUserDetail && currentEntryId != null && currentEntryId == returnOriginEntryId) {
                returnToPlayerComments = false
                returnOriginEntryId = null
                hasVisitedUserDetail = false
                // 从评论区跳转他人主页后返回：瞬时原位恢复播放页与评论区，绝不重播入场动画
                snapFullPlayerInstantly = true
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

    // 统一驱动全屏播放层物理弹簧过渡（进出均采用临界阻尼弹簧；从他人主页返回评论区时瞬时原位恢复）
    val playerTransition = updateTransition(targetState = showFullPlayer, label = "fullPlayerOverlay")
    val expandProgress by playerTransition.animateFloat(
        transitionSpec = {
            if (snapFullPlayerInstantly) {
                snap()
            } else if (targetState) {
                spring(dampingRatio = 0.88f, stiffness = 310f, visibilityThreshold = 0.0005f)
            } else {
                spring(dampingRatio = 0.92f, stiffness = 350f, visibilityThreshold = 0.0005f)
            }
        },
        label = "playerCoverExpand"
    ) { shown -> if (shown) 1f else 0f }
    val slideFraction by playerTransition.animateFloat(
        transitionSpec = {
            if (snapFullPlayerInstantly) {
                snap()
            } else if (targetState) {
                spring(dampingRatio = 0.88f, stiffness = 280f, visibilityThreshold = 0.0005f)
            } else {
                spring(dampingRatio = 0.94f, stiffness = 360f, visibilityThreshold = 0.0005f)
            }
        },
        label = "playerSlide"
    ) { shown -> if (shown) 0f else 1f }
    val playerScale by playerTransition.animateFloat(
        transitionSpec = {
            if (snapFullPlayerInstantly) snap()
            else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 320f, visibilityThreshold = 0.0005f)
        },
        label = "playerScale"
    ) { shown -> if (shown) 1f else 0.96f }
    val playerAlpha by playerTransition.animateFloat(
        transitionSpec = {
            if (snapFullPlayerInstantly) snap()
            else tween(motion.duration(220))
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
                    if (returnToPlayerComments && targetState.destination.route == ROUTE_USER_DETAIL) {
                        ExitTransition.None
                    } else if (isZoomRoute(targetState.destination.route)) {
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
                        onOpenAccountManager = { navController.navigate(ROUTE_ACCOUNT_MANAGER) },
                        onOpenMessages = { navController.navigate(ROUTE_MESSAGES) },
                        onOpenDevTools = { navController.navigate(ROUTE_DEVTOOLS) },
                        onOpenUserProfile = ::openUser,
                        onOpenPlayer = { showFullPlayer = true }
                    )
                }

                composable(
                    route = ROUTE_PLAYLIST_DETAIL,
                    arguments = listOf(navArgument("playlistId") { type = NavType.LongType }),
                    enterTransition = { motion.detailEnterTransition(preferZoom = true) },
                    exitTransition = {
                        if (returnToPlayerComments && targetState.destination.route == ROUTE_USER_DETAIL) {
                            ExitTransition.None
                        } else {
                            motion.backgroundExitTransition(preferZoom = false)
                        }
                    },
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
                    enterTransition = {
                        if (returnToPlayerComments) EnterTransition.None
                        else motion.detailEnterTransition(preferZoom = false)
                    },
                    exitTransition = { motion.backgroundExitTransition(preferZoom = true) },
                    popEnterTransition = { motion.backgroundPopEnterTransition(preferZoom = true) },
                    popExitTransition = {
                        if (returnToPlayerComments) ExitTransition.None
                        else motion.detailPopExitTransition(preferZoom = false)
                    }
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
                    route = ROUTE_ACCOUNT_MANAGER,
                    enterTransition = { motion.detailEnterTransition(preferZoom = false) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = false) }
                ) {
                    AccountManagerScreen(
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = ROUTE_MESSAGES,
                    enterTransition = { motion.detailEnterTransition(preferZoom = false) },
                    popExitTransition = { motion.detailPopExitTransition(preferZoom = false) }
                ) {
                    MessagesScreen(
                        onBack = { navController.popBackStack() },
                        onOpenUserProfile = ::openUser,
                        onOpenSongComments = { songId, targetCommentId, parentCommentId ->
                            sharedPlayerViewModel.loadCommentsForTrack(
                                trackId = songId,
                                targetCommentId = targetCommentId,
                                parentCommentId = parentCommentId
                            )
                            showMessageCommentsSheet = true
                        }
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

            // 悬浮底栏与迷你歌栏采用独立 Box + GPU translationY 弹簧位移，消除 Column 收缩卸载导致的 8dp 顿挫跳动
            val miniPlayerOffsetY by animateDpAsState(
                targetValue = if (showBottomBar) (-70).dp else 0.dp,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
                label = "miniPlayerVerticalOffset"
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                AnimatedVisibility(
                    visible = showBottomBar,
                    enter = slideInVertically(spring(dampingRatio = 0.88f, stiffness = 360f)) { it } +
                        fadeIn(tween(200)),
                    exit = slideOutVertically(spring(dampingRatio = 0.92f, stiffness = 380f)) { it } +
                        fadeOut(tween(170))
                ) {
                    FloatingGlassBottomBar(
                        current = lastActiveTab,
                        onSelect = ::switchTab
                    )
                }

                AnimatedVisibility(
                    visible = showMiniPlayer,
                    enter = slideInVertically(spring(dampingRatio = 0.88f, stiffness = 360f)) { it / 2 } +
                        fadeIn(tween(200)),
                    exit = slideOutVertically(spring(dampingRatio = 0.92f, stiffness = 380f)) { it / 2 } +
                        fadeOut(tween(170)),
                    modifier = Modifier.graphicsLayer {
                        translationY = miniPlayerOffsetY.toPx()
                    }
                ) {
                    FloatingMiniPlayerBar(
                        playerController = playerController,
                        onOpenFullPlayer = {
                            snapFullPlayerInstantly = false
                            playerLaunchOriginRect = null
                            showFullPlayer = true
                        }
                    )
                }
            }
            }

            // 封面锚点展开时的柔和暗角遮罩，退出时优先淡出照亮底层列表
            if (playerLaunchOriginRect != null && isPlayerOverlayActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = expandProgress.coerceIn(0f, 1f)
                            alpha = p * p * 0.42f
                        }
                        .background(Color.Black)
                )
            }

            // 预热常驻全屏播放层：封面锚点物理弹簧弧线进出 + 底部歌栏平滑弹簧滑入
            val morphShape = remember { RoundedCornerShape(32.dp) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val origin = playerLaunchOriginRect
                        if (origin != null && size.width > 0f && size.height > 0f) {
                            val p = expandProgress.coerceIn(0f, 1f)
                            val isExpanding = showFullPlayer
                            // 展开时横向略领先，收起时纵向略领先，形成自然有机弧线而非直线往返
                            val txP = if (isExpanding) (p * 1.15f).coerceIn(0f, 1f) else (p * p * 0.35f + p * 0.65f)
                            val tyP = if (isExpanding) p else (p * 1.12f).coerceIn(0f, 1f)
                            val curScale = lerp(0.24f, 1f, p)
                            val originCenterX = (origin.left + origin.right) * 0.5f
                            val originCenterY = (origin.top + origin.bottom) * 0.5f
                            scaleX = curScale
                            scaleY = curScale
                            translationX = lerp(originCenterX - size.width * 0.5f, 0f, txP)
                            translationY = lerp(originCenterY - size.height * 0.5f, 0f, tyP)
                            // 非对称透明度曲线：展开快速凝实，收起中后段柔滑融入缩略图避免末尾骤闪
                            val alphaT = if (isExpanding) {
                                (p / 0.25f).coerceIn(0f, 1f)
                            } else {
                                ((p - 0.08f) / 0.50f).coerceIn(0f, 1f)
                            }
                            alpha = alphaT * alphaT * (3f - 2f * alphaT)
                            shadowElevation = lerp(26.dp.toPx(), 0f, p)
                            shape = morphShape
                            clip = p < 0.96f
                        } else {
                            translationX = 0f
                            translationY = size.height * slideFraction
                            scaleX = playerScale
                            scaleY = playerScale
                            alpha = playerAlpha
                            shadowElevation = 0f
                            clip = false
                        }
                        // 使用 Auto 避免首帧分配 10MB 离屏 FBO 纹理造成卡顿
                        compositingStrategy = CompositingStrategy.Auto
                    }
            ) {
                FullPlayerScreen(
                    onDismiss = {
                        snapFullPlayerInstantly = false
                        showFullPlayer = false
                    },
                    onOpenArtist = { id ->
                        snapFullPlayerInstantly = false
                        openArtist(id)
                    },
                    onOpenAlbum = { id ->
                        snapFullPlayerInstantly = false
                        openAlbum(id)
                    },
                    onOpenUserProfile = { id ->
                        snapFullPlayerInstantly = false
                        openUser(id)
                    },
                    onOpenUserProfileFromComments = { uid ->
                        returnOriginEntryId = backStackEntry?.id
                        hasVisitedUserDetail = false
                        returnToPlayerComments = true
                        // 先导航至他人主页，待路由切至 USER_DETAIL 后再瞬时隐藏播放层，避免暴露底层歌单页
                        openUser(uid)
                    },
                    initialOpenComments = pendingReopenComments,
                    onConsumeInitialOpenComments = { pendingReopenComments = false },
                    resetToCoverTick = resetToCoverTick,
                    isVisible = showFullPlayer,
                    isActiveOverlay = isPlayerOverlayActive,
                    freezeHighFreqTicks = playerTransition.isRunning,
                    viewModel = sharedPlayerViewModel
                )
            }

            // 消息中心直达的原版评论区浮层（与播放页共用完全一致的 CommentsSheetContent，不切歌）
            val msgCommentState by sharedPlayerViewModel.commentState.collectAsStateWithLifecycle()
            BackHandler(enabled = showMessageCommentsSheet && currentRoute == ROUTE_MESSAGES) {
                showMessageCommentsSheet = false
                sharedPlayerViewModel.clearCommentTrackOverride()
            }
            AnimatedVisibility(
                visible = showMessageCommentsSheet && currentRoute == ROUTE_MESSAGES,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                showMessageCommentsSheet = false
                                sharedPlayerViewModel.clearCommentTrackOverride()
                            }
                        )
                )
            }
            AnimatedVisibility(
                visible = showMessageCommentsSheet && currentRoute == ROUTE_MESSAGES,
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
                            state = msgCommentState,
                            onClose = {
                                showMessageCommentsSheet = false
                                sharedPlayerViewModel.clearCommentTrackOverride()
                            },
                            onSortChange = { sharedPlayerViewModel.loadComments(it) },
                            onLoadMore = { sharedPlayerViewModel.loadMoreComments() },
                            onLikeComment = { sharedPlayerViewModel.toggleCommentLike(it) },
                            onReplyClick = { target, parentId -> sharedPlayerViewModel.setReplyTarget(target, parentId) },
                            onClearReply = { sharedPlayerViewModel.setReplyTarget(null, null) },
                            onToggleInlineReplies = { sharedPlayerViewModel.toggleInlineReplies(it) },
                            onLoadMoreInlineReplies = { sharedPlayerViewModel.loadMoreInlineReplies(it) },
                            onLikeInlineReply = { parentId, reply -> sharedPlayerViewModel.toggleInlineReplyLike(parentId, reply) },
                            onSaveScrollPosition = { idx, offset -> sharedPlayerViewModel.saveCommentsScrollPosition(idx, offset) },
                            onOpenAuthorProfile = { uid -> openUser(uid) },
                            onSubmit = { sharedPlayerViewModel.submitComment(it) }
                        )
                    }
                }
            }

            // 全局顶部灵动岛提示浮层
            TopDynamicPillHost(modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}
