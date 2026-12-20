package com.cloudmusic.md3.feature.profile

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.designsystem.components.FrostedCard
import com.cloudmusic.md3.core.designsystem.components.Md3MusicProgressBar
import com.cloudmusic.md3.core.designsystem.theme.AlbumPalette
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.ChorusSegment
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

private const val CURRENT_APP_VERSION = "0.3"
private const val GITHUB_REPO_URL = "https://github.com/zhou1844/CloudMaterial"
private const val GITHUB_LATEST_RELEASE_PAGE = "https://github.com/zhou1844/CloudMaterial/releases/latest"
private const val GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/zhou1844/CloudMaterial/releases/latest"
private const val GITHUB_ACCELERATE_PREFIX = "https://hk.gh-proxy.org/"

data class AppUpdateInfo(
    val versionTag: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val acceleratedDownloadUrl: String,
    val htmlUrl: String
)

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

    private val _checkingUpdate = MutableStateFlow(false)
    val checkingUpdate: StateFlow<Boolean> = _checkingUpdate.asStateFlow()

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    fun dismissUpdateDialog() {
        _availableUpdate.value = null
    }

    /** 检查 GitHub 最新 Release（自动支持国内镜像加速通道） */
    fun checkAppUpdate() {
        if (_checkingUpdate.value) return
        viewModelScope.launch {
            _checkingUpdate.value = true
            val result = withContext(Dispatchers.IO) {
                fetchLatestReleaseInfo()
            }
            _checkingUpdate.value = false
            result.onSuccess { info ->
                if (info == null) {
                    DynamicIslandNotifier.post("当前已是最新版本", "v$CURRENT_APP_VERSION", DynamicPillType.SUCCESS, durationMs = 2200L)
                } else if (isRemoteVersionNewer(info.versionTag, CURRENT_APP_VERSION)) {
                    _availableUpdate.value = info
                } else {
                    DynamicIslandNotifier.post("当前已是最新版本", "v$CURRENT_APP_VERSION", DynamicPillType.SUCCESS, durationMs = 2200L)
                }
            }.onFailure {
                DynamicIslandNotifier.post("检查更新失败", "请检查网络连接后重试", DynamicPillType.ERROR, durationMs = 2400L)
            }
        }
    }

    /** 通过加速镜像直接调用系统 DownloadManager 下载新版本 APK */
    fun startAcceleratedUpdateDownload(info: AppUpdateInfo) {
        val urlToUse = info.acceleratedDownloadUrl.ifBlank { info.apkDownloadUrl }
        if (urlToUse.isBlank()) {
            openExternalUrl(info.htmlUrl.ifBlank { "$GITHUB_REPO_URL/releases" })
            return
        }
        runCatching {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val fileName = "CloudMaterial-${info.versionTag}.apk"
            val req = DownloadManager.Request(Uri.parse(urlToUse))
                .setTitle("CloudMaterial ${info.versionTag} 更新包")
                .setDescription("正在通过加速通道下载更新...")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                .setMimeType("application/vnd.android.package-archive")
            dm.enqueue(req)
            _availableUpdate.value = null
            DynamicIslandNotifier.post("已开始加速下载", "请在通知栏查看下载进度并点击安装", DynamicPillType.SUCCESS, durationMs = 2800L)
        }.onFailure {
            openExternalUrl(urlToUse)
            _availableUpdate.value = null
        }
    }

    fun openExternalUrl(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    private fun fetchLatestReleaseInfo(): Result<AppUpdateInfo?> = runCatching {
        // 方案 1（无 API 限流）：直接探测 GitHub /releases/latest 302 跳转获取最新 Tag，再从 expanded_assets 提取 APK 链接
        val tagFromPage = resolveLatestTagViaRedirect()
        if (!tagFromPage.isNullOrBlank()) {
            val htmlUrl = "$GITHUB_REPO_URL/releases/tag/$tagFromPage"
            val apkUrl = fetchApkUrlFromExpandedAssets(tagFromPage).orEmpty()
            val accelerated = if (apkUrl.startsWith("https://")) "${GITHUB_ACCELERATE_PREFIX}$apkUrl" else apkUrl
            val notes = fetchReleaseNotesOptional(tagFromPage)
                ?: "已检测到最新版本 $tagFromPage，点击下方按钮可通过加速通道直接下载安装包。"
            return@runCatching AppUpdateInfo(
                versionTag = tagFromPage,
                releaseNotes = notes,
                apkDownloadUrl = apkUrl,
                acceleratedDownloadUrl = accelerated,
                htmlUrl = htmlUrl
            )
        }

        // 方案 2（兜底）：请求 GitHub Releases JSON API
        val conn = (URL(GITHUB_LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7000
            readTimeout = 7000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "CloudMaterial/$CURRENT_APP_VERSION")
        }
        try {
            val code = conn.responseCode
            if (code == 404) return@runCatching null
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val obj = JSONObject(body)
                val tag = obj.optString("tag_name").trim().ifBlank { obj.optString("name").trim() }
                if (tag.isBlank()) return@runCatching null
                val notes = obj.optString("body").trim().ifBlank { "包含性能优化与体验改进。" }
                val htmlUrl = obj.optString("html_url").trim().ifBlank { "$GITHUB_REPO_URL/releases" }
                val assets = obj.optJSONArray("assets")
                var apkUrl = ""
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val dl = asset.optString("browser_download_url").trim()
                        if (dl.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = dl
                            break
                        }
                    }
                }
                val accelerated = if (apkUrl.startsWith("https://")) "${GITHUB_ACCELERATE_PREFIX}$apkUrl" else apkUrl
                return@runCatching AppUpdateInfo(
                    versionTag = tag,
                    releaseNotes = notes,
                    apkDownloadUrl = apkUrl,
                    acceleratedDownloadUrl = accelerated,
                    htmlUrl = htmlUrl
                )
            }
            error("HTTP $code")
        } finally {
            conn.disconnect()
        }
    }

    /** 通过 /releases/latest 重定向解析最新版本号（不受 api.github.com 60次/小时 IP 限流影响） */
    private fun resolveLatestTagViaRedirect(): String? {
        val candidates = listOf(
            GITHUB_LATEST_RELEASE_PAGE,
            "${GITHUB_ACCELERATE_PREFIX}$GITHUB_LATEST_RELEASE_PAGE"
        )
        for (endpoint in candidates) {
            val tag = runCatching {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android) CloudMaterial/$CURRENT_APP_VERSION")
                }
                try {
                    val code = conn.responseCode
                    val location = conn.getHeaderField("Location").orEmpty()
                    if (code in 300..399 && location.contains("/releases/tag/")) {
                        location.substringAfter("/releases/tag/").substringBefore('?').substringBefore('#').trim()
                    } else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            if (!tag.isNullOrBlank()) return tag
        }
        return null
    }

    /** 从 GitHub expanded_assets 片段提取最新 Release 的 APK 直链 */
    private fun fetchApkUrlFromExpandedAssets(tag: String): String? {
        val pageUrl = "$GITHUB_REPO_URL/releases/expanded_assets/$tag"
        val candidates = listOf(pageUrl, "${GITHUB_ACCELERATE_PREFIX}$pageUrl")
        val regex = Regex("""/zhou1844/CloudMaterial/releases/download/[^"'\s<>]+\.apk""", RegexOption.IGNORE_CASE)
        for (endpoint in candidates) {
            val path = runCatching {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android) CloudMaterial/$CURRENT_APP_VERSION")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        val html = conn.inputStream.bufferedReader().use { it.readText() }
                        regex.find(html)?.value
                    } else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            if (!path.isNullOrBlank()) return "https://github.com$path"
        }
        return null
    }

    /** 尝试补充 Release 更新日志（若触发 API 限流则静默忽略，不影响更新检测与下载） */
    private fun fetchReleaseNotesOptional(tag: String): String? = runCatching {
        val conn = (URL("https://api.github.com/repos/zhou1844/CloudMaterial/releases/tags/$tag").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3500
            readTimeout = 3500
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "CloudMaterial/$CURRENT_APP_VERSION")
        }
        try {
            if (conn.responseCode in 200..299) {
                JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    .optString("body")
                    .trim()
                    .takeIf { it.isNotBlank() }
            } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun isRemoteVersionNewer(remoteTag: String, currentVersion: String): Boolean {
        val numRegex = Regex("\\d+")
        val remoteParts = numRegex.findAll(remoteTag).mapNotNull { it.value.toIntOrNull() }.toList()
        val localParts = numRegex.findAll(currentVersion).mapNotNull { it.value.toIntOrNull() }.toList()
        if (remoteParts.isEmpty()) return false
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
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
    val checkingUpdate by viewModel.checkingUpdate.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    var cacheNotice by remember { mutableStateOf<String?>(null) }

    availableUpdate?.let { update ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissUpdateDialog() },
            title = {
                Text(
                    text = "发现新版本 ${update.versionTag}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "当前版本：v$CURRENT_APP_VERSION",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = update.releaseNotes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.startAcceleratedUpdateDownload(update) },
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text("加速下载更新")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                    Text("暂不更新")
                }
            }
        )
    }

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

        // 系统、更新与关于（与上方卡片完全统一的 Pure MD3 视觉语言）
        item {
            FrostedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("系统与关于", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))

                    SettingsActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = "清理图片与临时缓存",
                        subtitle = cacheNotice ?: "释放磁盘缓存空间，不影响已下载歌曲与登录状态",
                        onClick = { viewModel.clearCache { cacheNotice = it } }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    SettingsActionRow(
                        icon = Icons.Rounded.SystemUpdate,
                        title = "检查下载更新",
                        subtitle = if (checkingUpdate) "正在通过加速通道检测最新版本..." else "当前版本 v$CURRENT_APP_VERSION · 支持加速镜像下载",
                        trailing = if (checkingUpdate) {
                            {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                        } else null,
                        onClick = { viewModel.checkAppUpdate() }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    SettingsActionRow(
                        icon = Icons.Rounded.Code,
                        title = "项目 GitHub 主页",
                        subtitle = "github.com/zhou1844/CloudMaterial",
                        onClick = { viewModel.openExternalUrl(GITHUB_REPO_URL) }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    SettingsActionRow(
                        icon = Icons.Rounded.BugReport,
                        title = "开发者调试日志台",
                        subtitle = "实时查看各模块脱敏日志并支持一键导出",
                        onClick = onOpenDevTools
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    SettingsActionRow(
                        icon = Icons.Rounded.Info,
                        title = "关于 CloudMaterial",
                        subtitle = "v$CURRENT_APP_VERSION · Pure Material Design 3 (Material You)",
                        showArrow = false,
                        onClick = null
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    showArrow: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (trailing != null) {
            trailing()
        } else if (showArrow && onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
