package com.cloudmusic.md3.feature.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.database.entity.DownloadRecordEntity
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.designsystem.components.QualityBadgePill
import com.cloudmusic.md3.core.designsystem.components.TrackCoverOriginRegistry
import com.cloudmusic.md3.core.download.MediaDownloadManager
import com.cloudmusic.md3.core.model.AlbumRef
import com.cloudmusic.md3.core.model.ArtistRef
import com.cloudmusic.md3.core.model.PlaybackSource
import com.cloudmusic.md3.core.model.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadManager: MediaDownloadManager,
    val playerController: PlayerController
) : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }

    val downloads: StateFlow<List<DownloadRecordEntity>> = downloadManager.downloadedRecords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun playAll(startIndex: Int = 0) {
        val tracks = downloads.value.map { it.toOfflineTrack() }
        if (tracks.isNotEmpty()) {
            playerController.playTracks(tracks, startIndex, source = PlaybackSource.LOCAL_DOWNLOAD)
        }
    }

    fun deleteRecord(rec: DownloadRecordEntity) {
        viewModelScope.launch {
            downloadManager.deleteDownload(rec.trackId)
            DynamicIslandNotifier.post("已删除本地文件", rec.title, DynamicPillType.SUCCESS, durationMs = 2000L)
        }
    }

    fun deleteRecords(trackIds: Set<Long>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch {
            trackIds.forEach { downloadManager.deleteDownload(it) }
            DynamicIslandNotifier.post("已批量删除 ${trackIds.size} 首本地文件", type = DynamicPillType.SUCCESS, durationMs = 2200L)
        }
    }

    private fun DownloadRecordEntity.toOfflineTrack(): Track {
        val parsedArtists = artistsJson?.let { raw ->
            runCatching { json.decodeFromString<List<ArtistRef>>(raw) }.getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: artistText.split(" / ").map { ArtistRef(0L, it.trim()) }

        return Track(
            id = trackId,
            name = title,
            artists = parsedArtists,
            album = AlbumRef(0L, albumName, coverUrl),
            durationMs = 0L
        )
    }
}

/** 本地已下载歌曲列表页（支持删除确认与长按多选批量删除） */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel()
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var pendingDeleteSingle by remember { mutableStateOf<DownloadRecordEntity?>(null) }
    var pendingBatchDelete by remember { mutableStateOf(false) }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds = emptySet()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 176.dp)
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
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "退出多选")
                        }
                        Text(
                            text = "已选 ${selectedIds.size} 首",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            selectedIds = if (selectedIds.size == downloads.size) {
                                emptySet()
                            } else {
                                downloads.map { it.trackId }.toSet()
                            }
                        }) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = "全选")
                        }
                    } else {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                        }
                        Text(
                            "本地已下载 (${downloads.size})",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f)
                        )
                        if (downloads.isNotEmpty()) {
                            Button(
                                onClick = {
                                    TrackCoverOriginRegistry.lastClickedCoverRect = null
                                    viewModel.playAll(0)
                                },
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("全部播放")
                            }
                        }
                    }
                }
            }

            if (downloads.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 80.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("暂无本地下载歌曲，可在播放页一键下载", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                itemsIndexed(downloads, key = { _, r -> r.trackId }) { idx, rec ->
                    val isSelected = rec.trackId in selectedIds
                    val coverBoundsRef = remember { arrayOfNulls<Rect>(1) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selectionMode && isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else Color.Transparent
                            )
                            .combinedClickable(
                                onClick = {
                                    if (selectionMode) {
                                        selectedIds = if (isSelected) selectedIds - rec.trackId else selectedIds + rec.trackId
                                    } else {
                                        TrackCoverOriginRegistry.lastClickedCoverRect = coverBoundsRef[0]
                                        viewModel.playAll(idx)
                                    }
                                },
                                onLongClick = {
                                    if (!selectionMode) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectionMode = true
                                        selectedIds = setOf(rec.trackId)
                                    }
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selectionMode) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = {
                                    selectedIds = if (isSelected) selectedIds - rec.trackId else selectedIds + rec.trackId
                                },
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        AsyncImage(
                            model = rec.coverUrl,
                            contentDescription = rec.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(50.dp)
                                .onGloballyPositioned { coords -> coverBoundsRef[0] = coords.boundsInRoot() }
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    rec.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(6.dp))
                                QualityBadgePill(text = rec.quality.shortBadge)
                                if (!rec.lyricsJson.isNullOrBlank()) {
                                    Spacer(Modifier.width(4.dp))
                                    QualityBadgePill(text = "词")
                                }
                            }
                            Text(
                                "${rec.artistText} · ${rec.format.uppercase()} · ${"%.1f".format(rec.sizeBytes / (1024f * 1024f))} MB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!selectionMode) {
                            IconButton(onClick = { pendingDeleteSingle = rec }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除本地文件")
                            }
                        }
                    }
                }
            }
        }

        // 多选模式底部批量删除栏
        if (selectionMode) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp, start = 20.dp, end = 20.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { pendingBatchDelete = true },
                        enabled = selectedIds.isNotEmpty(),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("删除选中 (${selectedIds.size})")
                    }
                }
            }
        }
    }

    // 单首删除确认弹窗
    pendingDeleteSingle?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSingle = null },
            title = { Text("删除本地下载") },
            text = { Text("确定删除《${rec.title}》的本地音频文件吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeleteSingle = null
                    viewModel.deleteRecord(rec)
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSingle = null }) {
                    Text("取消")
                }
            }
        )
    }

    // 批量删除确认弹窗
    if (pendingBatchDelete) {
        AlertDialog(
            onDismissRequest = { pendingBatchDelete = false },
            title = { Text("批量删除本地下载") },
            text = { Text("确定永久删除选中的 ${selectedIds.size} 首本地音频文件吗？") },
            confirmButton = {
                TextButton(onClick = {
                    val toDelete = selectedIds
                    pendingBatchDelete = false
                    selectionMode = false
                    selectedIds = emptySet()
                    viewModel.deleteRecords(toDelete)
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBatchDelete = false }) {
                    Text("取消")
                }
            }
        )
    }
}
