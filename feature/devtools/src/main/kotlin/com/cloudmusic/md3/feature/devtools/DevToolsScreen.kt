package com.cloudmusic.md3.feature.devtools

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.logger.LogEntry
import com.cloudmusic.md3.core.logger.LogLevel

/**
 * In-app real-time Developer Debug Log Console.
 * Allows filtering by level or module tag, copying, clearing, and exporting logs via Android Share.
 */
@Composable
fun DevToolsScreen(
    onBack: () -> Unit
) {
    val entries by CloudLogger.memorySink.entries.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var minLevel by remember { mutableStateOf(LogLevel.DEBUG) }
    var keyword by remember { mutableStateOf("") }

    val filtered = remember(entries, minLevel, keyword) {
        entries.asReversed().filter { entry ->
            entry.level.priority >= minLevel.priority && (
                keyword.isBlank() ||
                    entry.tag.contains(keyword, ignoreCase = true) ||
                    entry.message.contains(keyword, ignoreCase = true)
                )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("开发者调试日志", style = MaterialTheme.typography.titleLarge)
                Text(
                    "已记录 ${entries.size} 条（当前显示 ${filtered.size} 条，敏感字段已自动脱敏）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = {
                val text = CloudLogger.memorySink.exportAsText(minLevel, keyword.ifBlank { null })
                clipboard.setText(AnnotatedString(text))
            }) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "复制日志")
            }
            IconButton(onClick = {
                val text = CloudLogger.memorySink.exportAsText(minLevel, keyword.ifBlank { null })
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "CloudMusicMD3 Debug Logs")
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                context.startActivity(Intent.createChooser(sendIntent, "导出调试日志"))
            }) {
                Icon(Icons.Rounded.Share, contentDescription = "导出分享日志")
            }
            IconButton(onClick = { CloudLogger.memorySink.clear() }) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = "清空日志")
            }
        }

        OutlinedTextField(
            value = keyword,
            onValueChange = { keyword = it },
            placeholder = { Text("按模块 Tag 或关键字过滤，如 ncm-api / audio / player") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(LogLevel.DEBUG, LogLevel.INFO, LogLevel.WARN, LogLevel.ERROR).forEach { lvl ->
                FilterChip(
                    selected = minLevel == lvl,
                    onClick = { minLevel = lvl },
                    label = { Text(lvl.name) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filtered, key = { it.id }) { entry ->
                LogEntryCard(entry)
            }
        }
    }
}

@Composable
private fun LogEntryCard(entry: LogEntry) {
    val levelColor = when (entry.level) {
        LogLevel.ERROR -> Color(0xFFFF6B6B)
        LogLevel.WARN -> Color(0xFFFFCA28)
        LogLevel.INFO -> Color(0xFF4FC3F7)
        LogLevel.DEBUG -> Color(0xFF81C784)
        LogLevel.VERBOSE -> Color(0xFFB0BEC5)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "[${entry.level.shortTag}] ${entry.tag}",
                color = levelColor,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = LogEntry.formatTimestamp(entry.timestampMs),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = entry.message,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )
        if (!entry.throwableStackTrace.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.throwableStackTrace!!.take(400),
                color = Color(0xFFFF8A80),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
