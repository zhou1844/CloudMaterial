package com.cloudmusic.md3.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.database.entity.DownloadRecordEntity
import com.cloudmusic.md3.core.designsystem.components.QualityBadgePill
import com.cloudmusic.md3.core.download.MediaDownloadManager
import com.cloudmusic.md3.core.model.AlbumRef
import com.cloudmusic.md3.core.model.ArtistRef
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
            playerController.playTracks(tracks, startIndex)
        }
    }

    fun deleteRecord(trackId: Long) {
        viewModelScope.launch { downloadManager.deleteDownload(trackId) }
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

/**
 * Clean local downloads list (#4: download settings moved exclusively into SettingsScreen).
 */
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel()
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()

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
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
                Text("本地已下载 (${downloads.size})", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (downloads.isNotEmpty()) {
                    Button(
                        onClick = { viewModel.playAll(0) },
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.playAll(idx) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = rec.coverUrl,
                        contentDescription = rec.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(50.dp)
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
                    IconButton(onClick = { viewModel.deleteRecord(rec.trackId) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除本地文件")
                    }
                }
            }
        }
    }
}
