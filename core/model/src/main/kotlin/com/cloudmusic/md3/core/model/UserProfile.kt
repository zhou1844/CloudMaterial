package com.cloudmusic.md3.core.model

import kotlinx.serialization.Serializable

@Serializable
data class VipInfo(
    val isVip: Boolean = false,
    val vipType: Int = 0,
    val redVipLevel: Int = 0,
    val badgeText: String = ""
)

@Serializable
data class UserLevelInfo(
    val level: Int = 0,
    val nowPlayCount: Int = 0,
    val nextPlayCount: Int = 0,
    val nowLoginCount: Int = 0,
    val nextLoginCount: Int = 0,
    val progress: Float = 0f
)

@Serializable
data class UserProfile(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val backgroundUrl: String? = null,
    val signature: String = "",
    val vip: VipInfo = VipInfo(),
    val level: Int = 0,
    val follows: Int = 0,
    val followeds: Int = 0,
    val listenSongs: Int = 0,
    val totalListenSeconds: Long = 0L,
    val createDays: Int = 0,
    val updatedAtEpochMs: Long = 0L
) {
    val totalListenHoursText: String
        get() {
            if (totalListenSeconds > 0L) {
                val hours = totalListenSeconds / 3600
                val minutes = (totalListenSeconds % 3600) / 60
                return if (hours > 0) "${hours}小时${minutes}分钟" else "${minutes}分钟"
            }
            return if (listenSongs > 0) "${listenSongs} 首" else "0 首"
        }

    val listenStatLabel: String
        get() = if (totalListenSeconds > 0L) "听歌时长" else "累计听歌"
}

@Serializable
data class CloudDiskSummary(
    val totalCount: Int,
    val usedBytes: Long,
    val maxBytes: Long,
    val tracks: List<Track>
)

/** 已保存的多账号登录会话快照 */
@Serializable
data class SavedAccountSession(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String = "",
    val vipType: Int = 0,
    val redVipLevel: Int = 0,
    val cookies: Map<String, String> = emptyMap(),
    val lastActiveMs: Long = 0L
)
