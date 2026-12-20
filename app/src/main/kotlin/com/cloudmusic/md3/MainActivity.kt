package com.cloudmusic.md3

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.cloudmusic.md3.core.designsystem.components.sizedNcmImageUrl
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.datastore.ThemeMode
import com.cloudmusic.md3.core.datastore.UserPreferences
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.designsystem.motion.MotionConfig
import com.cloudmusic.md3.core.designsystem.theme.AlbumPalette
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import com.cloudmusic.md3.core.audio.DesktopLyricsOverlayManager
import com.cloudmusic.md3.core.audio.Md3OverlayPalette
import com.cloudmusic.md3.core.designsystem.theme.CloudMusicMd3Theme
import com.cloudmusic.md3.core.designsystem.theme.DynamicColorEngine
import com.cloudmusic.md3.ui.CloudMusicAppRoot
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var playerController: PlayerController

    @Inject
    lateinit var prefsRepo: UserPreferencesRepository

    @Inject
    lateinit var desktopLyricsOverlayManager: DesktopLyricsOverlayManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }
        setContent {
            // 仅监听封面地址变化，避免播放进度刷新触发根视图重组
            val coverUrl by remember {
                playerController.playerState.map { it.currentTrack?.coverUrl }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = null)

            // 等待 DataStore 加载完成后再判定开屏页
            val loadedPrefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = null)
            val prefs = loadedPrefs ?: UserPreferences()

            val customPalette = remember(prefs.customSeedColorArgb) {
                AlbumPalette.fromSeed(Color(prefs.customSeedColorArgb))
            }
            var albumPalette by remember(customPalette) { mutableStateOf(customPalette) }

            val darkTheme = when (prefs.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            LaunchedEffect(coverUrl, prefs.dynamicCoverColorEnabled, customPalette) {
                if (!prefs.dynamicCoverColorEnabled || coverUrl.isNullOrBlank()) {
                    albumPalette = customPalette
                    return@LaunchedEffect
                }
                // 避开点击歌曲展开播放页的 420ms 过渡窗口，防止动画中途触发根主题全树重组掉帧
                delay(460L)
                albumPalette = withContext(Dispatchers.IO) {
                    runCatching {
                        val loader = SingletonImageLoader.get(this@MainActivity)
                        val tinyUrl = sizedNcmImageUrl(coverUrl, 120) ?: coverUrl
                        val req = ImageRequest.Builder(this@MainActivity)
                            .data(tinyUrl)
                            .size(120)
                            .allowHardware(false)
                            .build()
                        val result = loader.execute(req)
                        if (result is SuccessResult) {
                            val rawBmp: Bitmap = result.image.toBitmap()
                            val safeBmp = if (rawBmp.config == Bitmap.Config.HARDWARE) {
                                rawBmp.copy(Bitmap.Config.ARGB_8888, false)
                            } else {
                                rawBmp
                            }
                            DynamicColorEngine.extractFromBitmap(safeBmp)
                        } else {
                            customPalette
                        }
                    }.getOrDefault(customPalette)
                }
            }

            // 开屏页控制：数据未就绪前不提前关闭
            var splashDismissed by remember { mutableStateOf(false) }
            val splashFile = remember(loadedPrefs?.splashImagePath) {
                loadedPrefs?.splashImagePath?.let { File(it) }?.takeIf { it.exists() }
            }
            LaunchedEffect(loadedPrefs != null) {
                if (loadedPrefs == null) return@LaunchedEffect
                val file = loadedPrefs?.splashImagePath?.let { File(it) }?.takeIf { it.exists() }
                if (file != null) {
                    delay(1600L)
                }
                splashDismissed = true
            }

            val showSplashOverlay = !splashDismissed && (loadedPrefs == null || splashFile != null)

            // 固定纯正 MD3 动效配置
            val motionConfig = remember { MotionConfig() }

            CloudMusicMd3Theme(
                albumPalette = albumPalette,
                motionConfig = motionConfig,
                darkTheme = darkTheme
            ) {
                // 将完整 MD3 ColorScheme 实时同步至悬浮窗桌面歌词，确保深浅主题与动态取色 100% 统一
                val scheme = MaterialTheme.colorScheme
                LaunchedEffect(scheme) {
                    desktopLyricsOverlayManager.updateMd3Palette(
                        Md3OverlayPalette(
                            surfaceContainerHigh = scheme.surfaceContainerHigh.toArgb(),
                            surfaceContainerHighest = scheme.surfaceContainerHighest.toArgb(),
                            primaryContainer = scheme.primaryContainer.toArgb(),
                            onPrimaryContainer = scheme.onPrimaryContainer.toArgb(),
                            onSurface = scheme.onSurface.toArgb(),
                            onSurfaceVariant = scheme.onSurfaceVariant.toArgb(),
                            outlineVariant = scheme.outlineVariant.toArgb()
                        )
                    )
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    CloudMusicAppRoot(
                        playerController = playerController,
                        openPlayerOnTrackClick = prefs.openPlayerOnTrackClick
                    )

                    AnimatedVisibility(
                        visible = showSplashOverlay,
                        exit = fadeOut(tween(420)),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF0A0B0F))
                        ) {
                            if (splashFile != null) {
                                AsyncImage(
                                    model = splashFile,
                                    contentDescription = "开屏图片",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Text(
                                    text = "跳过",
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .statusBarsPadding()
                                        .padding(16.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.Black.copy(alpha = 0.50f))
                                        .clickable { splashDismissed = true }
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
