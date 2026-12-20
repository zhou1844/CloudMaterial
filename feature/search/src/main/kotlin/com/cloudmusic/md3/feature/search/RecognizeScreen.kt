package com.cloudmusic.md3.feature.search

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.designsystem.components.FrostedCard
import com.cloudmusic.md3.core.designsystem.components.SectionHeader
import com.cloudmusic.md3.core.designsystem.components.TrackRowItem
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.AlbumRef
import com.cloudmusic.md3.core.model.ArtistRef
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import com.cloudmusic.md3.core.ncm.api.NcmAudioFingerprinter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

enum class RecognizePhase {
    IDLE,
    RECORDING,
    DECODING_VIDEO,
    MATCHING,
    DONE,
    ERROR
}

data class RecognizePageUiState(
    val phase: RecognizePhase = RecognizePhase.IDLE,
    val statusText: String = "点击麦克风开始听歌识曲，或导入视频提取音轨识曲",
    val level: Float = 0f,
    val elapsedSec: Int = 0,
    val currentResults: List<Track> = emptyList(),
    val historyTracks: List<Track> = emptyList(),
    val errorMessage: String? = null
)

@HiltViewModel
class RecognizeViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val ncmClient: NcmClient,
    val playerController: PlayerController
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:recognize")
    private val historyFile: File get() = File(appContext.filesDir, "recognize_history.json")

    private val _uiState = MutableStateFlow(RecognizePageUiState())
    val uiState: StateFlow<RecognizePageUiState> = _uiState.asStateFlow()

    private var recognizeJob: Job? = null
    private val earlyStopFlag = AtomicBoolean(false)

    init {
        refreshHistory()
    }

    fun refreshHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            val saved: List<Track> = runCatching {
                if (!historyFile.exists()) return@runCatching emptyList()
                val arr = JSONArray(historyFile.readText())
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val arArr = o.optJSONArray("artists")
                        val artists = buildList {
                            if (arArr != null) {
                                for (j in 0 until arArr.length()) {
                                    val a = arArr.optJSONObject(j) ?: continue
                                    add(ArtistRef(id = a.optLong("id"), name = a.optString("name")))
                                }
                            }
                        }
                        add(
                            Track(
                                id = o.optLong("id"),
                                name = o.optString("name"),
                                artists = artists,
                                album = AlbumRef(
                                    id = o.optLong("albumId"),
                                    name = o.optString("albumName"),
                                    coverUrl = o.optString("coverUrl").takeIf { it.isNotBlank() }
                                ),
                                durationMs = o.optLong("durationMs"),
                                fee = o.optInt("fee")
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(historyTracks = saved) }
        }
    }

    private fun appendToHistory(newTracks: List<Track>) {
        if (newTracks.isEmpty()) return
        val existing = _uiState.value.historyTracks
        val seen = HashSet<Long>()
        val merged = ArrayList<Track>(newTracks.size + existing.size)
        for (t in newTracks) {
            if (seen.add(t.id)) merged.add(t)
        }
        for (t in existing) {
            if (seen.add(t.id)) merged.add(t)
        }
        val capped = merged.take(120)
        _uiState.update { it.copy(historyTracks = capped) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val arr = JSONArray()
                capped.forEach { t ->
                    val arArr = JSONArray()
                    t.artists.forEach { a ->
                        arArr.put(JSONObject().put("id", a.id).put("name", a.name))
                    }
                    arr.put(
                        JSONObject()
                            .put("id", t.id)
                            .put("name", t.name)
                            .put("artists", arArr)
                            .put("albumId", t.album.id)
                            .put("albumName", t.album.name)
                            .put("coverUrl", t.coverUrl.orEmpty())
                            .put("durationMs", t.durationMs)
                            .put("fee", t.fee)
                    )
                }
                historyFile.writeText(arr.toString())
            }
        }
    }

    fun clearHistory() {
        _uiState.update { it.copy(historyTracks = emptyList()) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { if (historyFile.exists()) historyFile.delete() }
        }
        DynamicIslandNotifier.post("已清空识曲记录", type = DynamicPillType.SUCCESS, durationMs = 1800L)
    }

    /** 多窗口声纹匹配：提升候选曲目数量与复杂背景音识别率 */
    private suspend fun matchMultiWindow(monoPcm: FloatArray, sampleRate: Int): List<Track> {
        val merged = LinkedHashMap<Long, Track>()
        val totalSec = monoPcm.size.toFloat() / sampleRate.toFloat()

        // 窗口 1：主窗口（完整片段，最多 9s）
        val mainLimit = minOf(monoPcm.size, sampleRate * 9)
        val mainSlice = if (mainLimit == monoPcm.size) monoPcm else monoPcm.copyOf(mainLimit)
        val fpMain = withContext(Dispatchers.Default) {
            NcmAudioFingerprinter.generateFingerprint(mainSlice, sampleRate)
        }
        runCatching { ncmClient.search.recognizeAudio(fpMain.rawdata, fpMain.formDurationSec) }
            .getOrDefault(emptyList())
            .forEach { merged.putIfAbsent(it.id, it) }

        // 窗口 2：若时长 >= 5.5s 且当前结果不足 8 首，补识后半段窗口以丰富候选结果
        if (totalSec >= 5.5f && merged.size < 8) {
            val tailLen = minOf(monoPcm.size, sampleRate * (if (totalSec >= 10f) 6 else 4))
            val tailStart = (monoPcm.size - tailLen).coerceAtLeast(0)
            val tailSlice = monoPcm.copyOfRange(tailStart, tailStart + tailLen)
            val fpTail = withContext(Dispatchers.Default) {
                NcmAudioFingerprinter.generateFingerprint(tailSlice, sampleRate)
            }
            runCatching { ncmClient.search.recognizeAudio(fpTail.rawdata, fpTail.formDurationSec) }
                .getOrDefault(emptyList())
                .forEach { merged.putIfAbsent(it.id, it) }
        }

        // 窗口 3：若为较长视频音轨（>= 11s）且候选仍不足 10 首，补识中段 6s
        if (totalSec >= 11f && merged.size < 10) {
            val midLen = sampleRate * 6
            val midStart = ((monoPcm.size - midLen) / 2).coerceAtLeast(0)
            val midSlice = monoPcm.copyOfRange(midStart, (midStart + midLen).coerceAtMost(monoPcm.size))
            val fpMid = withContext(Dispatchers.Default) {
                NcmAudioFingerprinter.generateFingerprint(midSlice, sampleRate)
            }
            runCatching { ncmClient.search.recognizeAudio(fpMid.rawdata, fpMid.formDurationSec) }
                .getOrDefault(emptyList())
                .forEach { merged.putIfAbsent(it.id, it) }
        }

        return merged.values.toList()
    }

    private fun friendlyErrorMessage(err: Throwable, fallback: String): String {
        val raw = err.message?.trim().orEmpty()
        if (raw.isEmpty()) return fallback
        // 避免将英文底层异常原文直接暴露在界面上
        val hasChinese = raw.any { it in '\u4E00'..'\u9FFF' }
        return if (hasChinese) raw else fallback
    }

    /** 麦克风实时听歌识曲（最长录制 15 秒，录音期间可随时提前结束并立即识别） */
    fun startMicRecognize() {
        recognizeJob?.cancel()
        earlyStopFlag.set(false)
        if (playerController.playerState.value.isPlaying) {
            playerController.setPlaying(false)
        }
        _uiState.update {
            it.copy(
                phase = RecognizePhase.RECORDING,
                statusText = "正在聆听周围音乐 (0/15秒)，可随时提前结束并识别",
                level = 0f,
                elapsedSec = 0,
                errorMessage = null
            )
        }
        recognizeJob = viewModelScope.launch {
            try {
                val audio = AudioRecognizeHelper.recordMicMono8k(
                    durationSec = 15,
                    shouldStopEarly = { earlyStopFlag.get() },
                    onLevel = { lv -> _uiState.update { it.copy(level = lv) } },
                    onProgressSec = { sec ->
                        _uiState.update {
                            it.copy(
                                elapsedSec = sec,
                                statusText = "正在聆听周围音乐 (${sec}/15秒)，点击停止可提前识别"
                            )
                        }
                    }
                )
                val capturedSec = audio.monoPcm.size.toFloat() / audio.sampleRate.toFloat()
                if (capturedSec < 1.8f) {
                    _uiState.update {
                        it.copy(
                            phase = RecognizePhase.IDLE,
                            level = 0f,
                            statusText = "录音时长不足 2 秒，请稍多录制一会再识别"
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(phase = RecognizePhase.MATCHING, level = 0f, statusText = "正在分析声纹并匹配曲库...")
                }
                val tracks = matchMultiWindow(audio.monoPcm, audio.sampleRate)
                if (tracks.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            phase = RecognizePhase.DONE,
                            statusText = "识别成功，为你找到 ${tracks.size} 首候选歌曲",
                            currentResults = tracks
                        )
                    }
                    appendToHistory(tracks)
                    DynamicIslandNotifier.post("听歌识曲成功", tracks.first().name, DynamicPillType.SUCCESS, durationMs = 2400L)
                } else {
                    _uiState.update {
                        it.copy(
                            phase = RecognizePhase.ERROR,
                            statusText = "未能识别出歌曲，请靠近音源或重试",
                            errorMessage = "未匹配到曲库歌曲"
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                log.e("Mic recognize failed", err)
                val msg = friendlyErrorMessage(err, "听歌识曲失败，请稍后重试")
                _uiState.update {
                    it.copy(
                        phase = RecognizePhase.ERROR,
                        statusText = msg,
                        errorMessage = msg
                    )
                }
            }
        }
    }

    /** 录音阶段提前结束并立即使用已录片段进行识别 */
    fun finishEarlyAndRecognize() {
        if (_uiState.value.phase == RecognizePhase.RECORDING) {
            earlyStopFlag.set(true)
            _uiState.update {
                it.copy(statusText = "正在结束录音并立即识别...")
            }
        } else {
            cancelOngoingTask()
        }
    }

    /** 导入视频/音频提取最长 15 秒音轨进行多窗口识曲 */
    fun recognizeFromVideoUri(uri: Uri) {
        recognizeJob?.cancel()
        earlyStopFlag.set(false)
        _uiState.update {
            it.copy(
                phase = RecognizePhase.DECODING_VIDEO,
                statusText = "正在提取视频音轨...",
                level = 0f,
                errorMessage = null
            )
        }
        recognizeJob = viewModelScope.launch {
            try {
                val audio = AudioRecognizeHelper.extractMonoPcmFromMediaUri(appContext, uri, maxCaptureSec = 15)
                _uiState.update {
                    it.copy(phase = RecognizePhase.MATCHING, statusText = "正在分析视频音轨并匹配曲库...")
                }
                val tracks = matchMultiWindow(audio.monoPcm, audio.sampleRate)
                if (tracks.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            phase = RecognizePhase.DONE,
                            statusText = "视频识曲成功，共找到 ${tracks.size} 首候选歌曲",
                            currentResults = tracks
                        )
                    }
                    appendToHistory(tracks)
                    DynamicIslandNotifier.post("视频识曲成功", tracks.first().name, DynamicPillType.SUCCESS, durationMs = 2400L)
                } else {
                    _uiState.update {
                        it.copy(
                            phase = RecognizePhase.ERROR,
                            statusText = "未能在视频中识别出曲库歌曲，可换一段含清晰旋律的视频重试",
                            errorMessage = "未匹配到曲库歌曲"
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                log.e("Video recognize failed", err)
                val msg = friendlyErrorMessage(err, "视频识曲失败，请检查文件格式后重试")
                _uiState.update {
                    it.copy(
                        phase = RecognizePhase.ERROR,
                        statusText = msg,
                        errorMessage = msg
                    )
                }
            }
        }
    }

    /** 仅停止当前录音/匹配任务，不清空已识别结果和历史记录 */
    fun cancelOngoingTask() {
        earlyStopFlag.set(false)
        recognizeJob?.cancel()
        recognizeJob = null
        _uiState.update {
            if (it.phase == RecognizePhase.RECORDING || it.phase == RecognizePhase.DECODING_VIDEO || it.phase == RecognizePhase.MATCHING) {
                it.copy(
                    phase = RecognizePhase.IDLE,
                    level = 0f,
                    statusText = "已停止识曲，可随时重新开始"
                )
            } else it
        }
    }
}

/** Pure MD3 独立听歌识曲页面（含麦克风收音、视频识曲、本次多候选结果与右上角历史记录入口） */
@Composable
fun RecognizeScreen(
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    viewModel: RecognizeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerController.playerState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val isBusy = state.phase == RecognizePhase.RECORDING ||
        state.phase == RecognizePhase.DECODING_VIDEO ||
        state.phase == RecognizePhase.MATCHING

    DisposableEffect(Unit) {
        onDispose { viewModel.cancelOngoingTask() }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startMicRecognize()
        } else {
            DynamicIslandNotifier.post("需要麦克风权限", "授予录音权限后即可使用听歌识曲", DynamicPillType.ERROR)
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.recognizeFromVideoUri(uri)
        }
    }

    fun triggerMicRecognize() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startMicRecognize()
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val pulseScale by animateFloatAsState(
        targetValue = if (state.phase == RecognizePhase.RECORDING) 1f + state.level * 0.30f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 360f),
        label = "recognizePagePulse"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 160.dp)
    ) {
        // 顶栏（右侧为 Pure MD3 无字历史记录图标按钮）
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Text(
                    text = "听歌识曲",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalIconButton(
                    onClick = onOpenHistory,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "识曲历史记录",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Pure MD3 声纹识曲主舞台卡片
        item {
            FrostedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(vertical = 6.dp)
                            .size(124.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.phase == RecognizePhase.RECORDING) {
                            Box(
                                modifier = Modifier
                                    .size(120.dp)
                                    .graphicsLayer {
                                        scaleX = pulseScale
                                        scaleY = pulseScale
                                    }
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(90.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isBusy) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.primaryContainer
                                )
                                .clickable {
                                    when (state.phase) {
                                        RecognizePhase.RECORDING -> viewModel.finishEarlyAndRecognize()
                                        RecognizePhase.DECODING_VIDEO, RecognizePhase.MATCHING -> viewModel.cancelOngoingTask()
                                        else -> triggerMicRecognize()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            when (state.phase) {
                                RecognizePhase.DECODING_VIDEO, RecognizePhase.MATCHING -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(34.dp),
                                        strokeWidth = 3.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                                RecognizePhase.RECORDING -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "停止聆听",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                                else -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = "开始听歌识曲",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = state.statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.phase == RecognizePhase.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                when (state.phase) {
                                    RecognizePhase.RECORDING -> viewModel.finishEarlyAndRecognize()
                                    RecognizePhase.DECODING_VIDEO, RecognizePhase.MATCHING -> viewModel.cancelOngoingTask()
                                    else -> triggerMicRecognize()
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = if (isBusy) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = when (state.phase) {
                                    RecognizePhase.RECORDING -> "结束并识别"
                                    RecognizePhase.DECODING_VIDEO, RecognizePhase.MATCHING -> "取消识别"
                                    else -> "麦克风识曲"
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        OutlinedButton(
                            onClick = { videoPickerLauncher.launch(arrayOf("video/*", "audio/*")) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VideoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "导入视频识曲",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // 本次识别结果（全部候选曲目展示，点击播放后返回仍在识曲页）
        if (state.currentResults.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                SectionHeader(
                    title = "本次识别结果",
                    subtitle = "共匹配到 ${state.currentResults.size} 首候选歌曲"
                )
            }
            itemsIndexed(state.currentResults, key = { idx, t -> "cur_${idx}_${t.id}" }) { idx, track ->
                TrackRowItem(
                    track = track,
                    index = idx,
                    isActive = playerState.currentTrack?.id == track.id,
                    onClick = {
                        viewModel.playerController.playTracks(state.currentResults, idx)
                    }
                )
            }
        }
    }
}

/** Pure MD3 独立识曲历史记录二级页面（本地持久化保存，返回播放页不丢失） */
@Composable
fun RecognizeHistoryScreen(
    onBack: () -> Unit,
    viewModel: RecognizeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerController.playerState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshHistory()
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
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "识曲历史记录",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "本地持久保存 · 共 ${state.historyTracks.size} 首",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.historyTracks.isNotEmpty()) {
                    FilledTonalIconButton(
                        onClick = { viewModel.clearHistory() },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "清空识曲历史",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (state.historyTracks.isEmpty()) {
            item {
                FrostedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "暂无识曲历史记录",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "听歌识曲或视频识曲成功后，歌曲会自动保存在这里",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            itemsIndexed(state.historyTracks, key = { idx, t -> "hist_${idx}_${t.id}" }) { idx, track ->
                TrackRowItem(
                    track = track,
                    index = idx,
                    isActive = playerState.currentTrack?.id == track.id,
                    onClick = {
                        viewModel.playerController.playTracks(state.historyTracks, idx)
                    }
                )
            }
        }
    }
}
