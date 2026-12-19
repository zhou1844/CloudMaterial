package com.cloudmusic.md3.core.model

import kotlinx.serialization.Serializable

@Serializable
data class PlaylistSummary(
    val id: Long,
    val name: String,
    val coverUrl: String,
    val trackCount: Int = 0,
    val playCount: Long = 0L,
    val creatorName: String = "",
    val creatorId: Long = 0L,
    val description: String? = null,
    val isSubscribed: Boolean = false,
    val isLikedPlaylist: Boolean = false,
    val privacy: Int = 0
) {
    val isPrivate: Boolean get() = privacy == 10
}

@Serializable
data class PlaylistDetail(
    val summary: PlaylistSummary,
    val tracks: List<Track>,
    val tags: List<String> = emptyList()
)

@Serializable
data class PlaylistCategory(
    val name: String,
    val hot: Boolean = false
)

@Serializable
data class LyricWord(
    val startMs: Long,
    val durationMs: Long,
    val text: String
) {
    val endMs: Long get() = startMs + durationMs.coerceAtLeast(1L)
}

@Serializable
data class LyricLine(
    val timeMs: Long,
    val endMs: Long = 0L,
    val text: String,
    val translatedText: String? = null,
    val romanizedText: String? = null,
    val words: List<LyricWord> = emptyList()
)

@Serializable
data class LyricDocument(
    val trackId: Long,
    val lines: List<LyricLine>,
    val isInstrumental: Boolean = false,
    val hasTranslation: Boolean = false,
    val hasRomanization: Boolean = false,
    val isVerbatim: Boolean = false
) {
    fun activeIndexAt(positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        var ans = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }
}
