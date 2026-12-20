package com.cloudmusic.md3.feature.profile

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.cloudmusic.md3.core.datastore.ProgressBarStyle
import com.cloudmusic.md3.core.datastore.ThemeMode
import com.cloudmusic.md3.core.datastore.UserPreferences
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.designsystem.components.FrostedCard
import com.cloudmusic.md3.core.designsystem.components.Md3MusicProgressBar
import com.cloudmusic.md3.core.designsystem.theme.AlbumPalette
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.ChorusSegment
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsRepo: UserPreferencesRepository
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDynamicCoverColorEnabled(enabled) }
    fun setCustomSeedColor(argb: Long) = viewModelScope.launch {
        prefsRepo.setCustomSeedColorArgb(argb)
        prefsRepo.setDynamicCoverColorEnabled(false)
    }
    fun setProgressBarStyle(style: ProgressBarStyle) = viewModelScope.launch {
        prefsRepo.setProgressBarStyle(style)
    }
    fun setPreferredQuality(q: AudioQuality) = viewModelScope.launch { prefsRepo.setPreferredQuality(q) }
    fun setDownloadQuality(q: AudioQuality) = viewModelScope.launch { prefsRepo.setDownloadQuality(q) }
    fun setAutoDownloadLyrics(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoDownloadLyrics(enabled) }
    fun setAllowMixWithOtherApps(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAllowMixWithOtherApps(enabled) }
    fun setOpenPlayerOnTrackClick(enabled: Boolean) = viewModelScope.launch { prefsRepo.setOpenPlayerOnTrackClick(enabled) }
    fun setDesktopLyricsEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setDesktopLyricsEnabled(enabled)
        if (!enabled) prefsRepo.setDesktopLyricsLocked(false)
    }
    fun setDesktopLyricsLocked(locked: Boolean) = viewModelScope.launch { prefsRepo.setDesktopLyricsLocked(locked) }
    fun setDesktopLyricsOpacity(opacity: Float) = viewModelScope.launch { prefsRepo.setDesktopLyricsOpacity(opacity) }

    fun saveDownloadFolder(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            val label = docId?.substringAfter(':', docId)?.ifBlank { "自定义目录" } ?: "自定义目录"
            prefsRepo.setDownloadFolder(treeUri.toString(), label)
        }
    }

    fun resetDownloadFolder() {
        viewModelScope.launch { prefsRepo.setDownloadFolder(null, "Music/CloudMusicMD3") }
    }

    fun saveCustomSplashImage(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val target = File(context.filesDir, "custom_splash.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { out -> input.copyTo(out) }
                }
                prefsRepo.setSplashImagePath(target.absolutePath)
            }
        }
    }

    fun clearCustomSplashImage() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(context.filesDir, "custom_splash.jpg").delete() }
            prefsRepo.setSplashImagePath(null)
        }
    }

    fun clearCache(onDone: (String) -> Unit) {
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) {
                var bytes = 0L
                context.cacheDir.walkBottomUp().forEach { f ->
                    if (f.isFile) {
                        bytes += f.length()
                        f.delete()
                    }
                }
                bytes
            }
            onDone("已清理 ${"%.1f".format(freed / (1024f * 1024f))} MB 缓存")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenDevTools: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    var cacheNotice by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) viewModel.saveCustomSplashImage(uri)
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) viewModel.saveDownloadFolder(treeUri)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 140.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
                Text("设置", style = MaterialTheme.typography.titleLarge)
            }
        }

        // 外观、主题色与自定义开屏图
        item {
            FrostedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("外观与个性化", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Text("主题模式", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("封面实时动态取色", style = MaterialTheme.typography.titleSmall)
                            Text("跟随当前播放歌曲封面自动生成 MD3 主题色", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.dynamicCoverColorEnabled,
                            onCheckedChange = viewModel::setDynamicColor
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (prefs.dynamicCoverColorEnabled) "自定义 MD3 主题色（点选任意色块即切换为固定主题色）" else "当前 MD3 主题色",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AlbumPalette.PRESET_SEEDS.forEach { (label, argb) ->
                            val isSelected = !prefs.dynamicCoverColorEnabled && prefs.customSeedColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.25f),
                                        shape = CircleShape
                                    )
                                    .clickable { viewModel.setCustomSeedColor(argb) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = label,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text("自定义开屏图片", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val splashFile = prefs.splashImagePath?.let { File(it) }?.takeIf { it.exists() }
                        if (splashFile != null) {
                            AsyncImage(
                                model = splashFile,
                                contentDescription = "当前开屏图",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 56.dp, height = 88.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (splashFile != null) "已设置自定义开屏图（启动展示 1.5 秒）" else "未设置自定义开屏图",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { imagePicker.launch("image/*") }) {
                                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("选择图片")
                                }
                                if (splashFile != null) {
                                    OutlinedButton(onClick = { viewModel.clearCustomSplashImage() }) {
                                        Text("恢复默认")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 播放进度条样式选择（带实时预览）
        item {
            var previewFraction by remember { mutableFloatStateOf(0.42f) }
            var previewDragging by remember { mutableStateOf(false) }
            val demoChorus = remember { listOf(ChorusSegment(startMs = 68_000L, endMs = 112_000L)) }

            LaunchedEffect(previewDragging) {
                while (!previewDragging) {
                    kotlinx.coroutines.delay(50L)
                    previewFraction = (previewFraction + 0.0028f).let { if (it > 0.96f) 0.12f else it }
                }
            }

            FrostedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("播放进度条样式", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = prefs.progressBarStyle.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    // 实时可拖动预览区
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Column {
                            Md3MusicProgressBar(
                                fraction = previewFraction,
                                isPlaying = true,
                                styleName = prefs.progressBarStyle.name,
                                activeColor = MaterialTheme.colorScheme.primary,
                                inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                                thumbColor = MaterialTheme.colorScheme.primary,
                                chorusColor = MaterialTheme.colorScheme.primary,
                                chorusSegments = demoChorus,
                                durationMs = 240_000L,
                                onSeekStart = {
                                    previewDragging = true
                                    previewFraction = it
                                },
                                onSeekChange = { previewFraction = it },
                                onSeekFinish = {
                                    previewFraction = it
                                    previewDragging = false
                                }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val sec = (previewFraction * 240).toInt()
                                Text(
                                    text = "%02d:%02d".format(sec / 60, sec % 60),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "实时预览 · 可拖动体验",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "04:00",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ProgressBarStyle.entries) { style ->
                            FilterChip(
                                selected = prefs.progressBarStyle == style,
                                onClick = { viewModel.setProgressBarStyle(style) },
                                label = { Text(style.label) }
                            )
                        }
                    }
                }
            }
        }

        // 音质与下载设置
        item {
            FrostedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("音质与下载", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Text("默认在线播放音质", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AudioQuality.entries.reversed()) { q ->
                            FilterChip(
                                selected = prefs.preferredQuality == q,
                                onClick = { viewModel.setPreferredQuality(q) },
                                label = { Text(q.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("默认歌曲下载音质", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AudioQuality.entries.reversed()) { q ->
                            FilterChip(
                                selected = prefs.downloadQuality == q,
                                onClick = { viewModel.setDownloadQuality(q) },
                                label = { Text(q.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val settingsCtx = androidx.compose.ui.platform.LocalContext.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("悬浮窗桌面歌词", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = when {
                                    prefs.desktopLyricsEnabled && prefs.desktopLyricsLocked -> "已开启（当前已锁定防误触）"
                                    prefs.desktopLyricsEnabled -> "已开启 · 拖动调整位置，轻点展开控制条"
                                    else -> "Pure MD3 胶囊风格，在桌面与其他应用上方同步显示歌词"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.desktopLyricsEnabled,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && !android.provider.Settings.canDrawOverlays(settingsCtx)) {
                                    com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier.post(
                                        title = "需要悬浮窗权限",
                                        subtitle = "请在系统设置中允许 CloudMaterial 显示在其他应用上层",
                                        type = com.cloudmusic.md3.core.designsystem.components.DynamicPillType.ERROR,
                                        durationMs = 3400L
                                    )
                                    val intent = Intent(
                                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${settingsCtx.packageName}")
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { settingsCtx.startActivity(intent) }
                                } else {
                                    viewModel.setDesktopLyricsEnabled(wantEnable)
                                }
                            }
                        )
                    }
                    if (prefs.desktopLyricsEnabled) {
                        var sliderOpacity by remember(prefs.desktopLyricsOpacity) {
                            mutableFloatStateOf(prefs.desktopLyricsOpacity)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("背景不透明度", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "${(sliderOpacity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        androidx.compose.material3.Slider(
                            value = sliderOpacity,
                            onValueChange = { sliderOpacity = it },
                            onValueChangeFinished = { viewModel.setDesktopLyricsOpacity(sliderOpacity) },
                            valueRange = 0f..1f
                        )
                    }
                    if (prefs.desktopLyricsEnabled && prefs.desktopLyricsLocked) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                viewModel.setDesktopLyricsLocked(false)
                                com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier.post(
                                    title = "已解锁桌面歌词",
                                    subtitle = "现在可以重新拖动或操作控制条",
                                    type = com.cloudmusic.md3.core.designsystem.components.DynamicPillType.SUCCESS,
                                    durationMs = 2000L
                                )
                            },
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text("解锁桌面歌词位置")
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("点击歌曲直接进入播放页", style = MaterialTheme.typography.titleSmall)
                            Text("非一起听状态下，点击列表歌曲自动平滑展开全屏播放界面", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.openPlayerOnTrackClick,
                            onCheckedChange = viewModel::setOpenPlayerOnTrackClick
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("允许与其他应用同时播放", style = MaterialTheme.typography.titleSmall)
                            Text("不抢占系统音频焦点，刷视频或玩游戏时音乐不会自动暂停", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.allowMixWithOtherApps,
                            onCheckedChange = viewModel::setAllowMixWithOtherApps
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("下载歌曲时自动保存歌词", style = MaterialTheme.typography.titleSmall)
                            Text("保证离线播放时同样显示同步歌词", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.autoDownloadLyrics,
                            onCheckedChange = viewModel::setAutoDownloadLyrics
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Text("下载保存文件夹", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = prefs.downloadFolderDisplay,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { folderPicker.launch(null) }) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("选择文件夹")
                        }
                        if (!prefs.downloadTreeUri.isNullOrBlank()) {
                            OutlinedButton(onClick = { viewModel.resetDownloadFolder() }) {
                                Text("恢复默认")
                            }
                        }
                    }
                }
            }
        }

        // 缓存清理、调试日志与关于
        item {
            FrostedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    ListItem(
                        leadingContent = { Icon(Icons.Rounded.CleaningServices, contentDescription = null) },
                        headlineContent = { Text("清理图片与临时缓存") },
                        supportingContent = { Text(cacheNotice ?: "释放磁盘缓存空间，不影响已下载歌曲与登录状态") },
                        modifier = Modifier.clickable { viewModel.clearCache { cacheNotice = it } }
                    )
                    ListItem(
                        leadingContent = { Icon(Icons.Rounded.BugReport, contentDescription = null) },
                        headlineContent = { Text("开发者调试日志台") },
                        supportingContent = { Text("实时查看各模块脱敏日志并支持一键导出") },
                        modifier = Modifier.clickable(onClick = onOpenDevTools)
                    )
                    ListItem(
                        headlineContent = { Text("关于 CloudMaterial") },
                        supportingContent = { Text("v0.2 · Pure Material Design 3 (Material You)") }
                    )
                }
            }
        }
    }
}
