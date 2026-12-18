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
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.datastore.ThemeMode
import com.cloudmusic.md3.core.datastore.UserPreferences
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.designsystem.motion.MotionConfig
import com.cloudmusic.md3.core.designsystem.theme.AlbumPalette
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }
        setContent {
            // Observe ONLY coverUrl (distinctUntilChanged) — prevents 200ms playback ticks from recomposing the root!
            val coverUrl by remember {
                playerController.playerState.map { it.currentTrack?.coverUrl }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = null)

            // Wait for DataStore to emit real prefs (null -> loaded) before evaluating Splash Screen (#4)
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
                albumPalette = withContext(Dispatchers.IO) {
                    runCatching {
                        val loader = ImageLoader(this@MainActivity)
                        val req = ImageRequest.Builder(this@MainActivity)
                            .data(coverUrl)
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

            // Bulletproof Splash Screen: never dismisses until DataStore has actually loaded (#4)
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

            // Pure MD3 locked motion config (BALANCED + PARALLAX_SLIDE + Bounce ON, zero glass blur)
            val motionConfig = remember { MotionConfig() }

            CloudMusicMd3Theme(
                albumPalette = albumPalette,
                motionConfig = motionConfig,
                darkTheme = darkTheme
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    CloudMusicAppRoot(playerController = playerController)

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
