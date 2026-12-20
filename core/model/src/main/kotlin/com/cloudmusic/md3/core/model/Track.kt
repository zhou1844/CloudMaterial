package com.cloudmusic.md3.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ArtistRef(
    val id: Long,
    val name: String,
    val avatarUrl: String? = null
)

@Serializable
data class AlbumRef(
    val id: Long,
    val name: String,
    val coverUrl: String? = null
)

@Serializable
enum class AudioQuality(
    val apiLevel: String,
    val label: String,
    val shortBadge: String,
    val fallbackOrder: Int
) {
    STANDARD("standard", "标准音质", "标准", 0),
    HIGHER("higher", "较高音质", "较高", 1),
    EXHIGH("exhigh", "极高音质", "HQ", 2),
    LOSSLESS("lossless", "无损音质", "SQ", 3),
    HIRES("hires", "Hi-Res 解析", "Hi-Res", 4),
    JYEFFECT("jyeffect", "高清臻音", "臻音", 5),
    SKY("sky", "沉浸环绕声", "环绕", 6),
    JYMASTER("jymaster", "超清母带", "母带", 7);

    companion object {
        fun fromApiLevel(level: String?): AudioQuality =
            entries.firstOrNull { it.apiLevel.equals(level, ignoreCase = true) } ?: EXHIGH
    }
}

@Serializable
data class ChorusSegment(
    val startMs: Long,
    val endMs: Long
) {
    val isValid: Boolean get() = endMs > startMs && startMs >= 0
}

@Serializable
data class Track(
    val id: Long,
    val name: String,
    val artists: List<ArtistRef>,
    val album: AlbumRef,
    val durationMs: Long,
    val fee: Int = 0,
    val privilegeMaxLevel: String? = null,
    val reason: String? = null,
    val isCloudTrack: Boolean = false,
    val isLiked: Boolean = false,
    val isAvailable: Boolean = true
) {
    val artistText: String
        get() = if (artists.isEmpty()) "未知歌手" else artists.joinToString(" / ") { it.name }

    val coverUrl: String?
        get() = album.coverUrl

    val isVipOnly: Boolean
        get() = fee == 1
}

@Serializable
data class PlaybackUrl(
    val trackId: Long,
    val url: String,
    val bitrate: Int,
    val sizeBytes: Long,
    val format: String,
    val actualQuality: AudioQuality,
    val isTrial: Boolean = false,
    val md5: String? = null
)
