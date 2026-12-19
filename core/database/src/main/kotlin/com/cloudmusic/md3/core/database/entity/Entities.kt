package com.cloudmusic.md3.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.EqPreset
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.UserProfile
import com.cloudmusic.md3.core.model.VipInfo

@Entity(tableName = "user_profiles")
data class UserProfileEntity(
    @PrimaryKey val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val backgroundUrl: String?,
    val signature: String,
    val isVip: Boolean,
    val vipType: Int,
    val redVipLevel: Int,
    val vipBadgeText: String,
    val level: Int,
    val follows: Int,
    val followeds: Int,
    val listenSongs: Int,
    val totalListenSeconds: Long,
    val createDays: Int,
    val updatedAtEpochMs: Long
) {
    fun toDomain(): UserProfile = UserProfile(
        userId = userId,
        nickname = nickname,
        avatarUrl = avatarUrl,
        backgroundUrl = backgroundUrl,
        signature = signature,
        vip = VipInfo(
            isVip = isVip,
            vipType = vipType,
            redVipLevel = redVipLevel,
            badgeText = vipBadgeText
        ),
        level = level,
        follows = follows,
        followeds = followeds,
        listenSongs = listenSongs,
        totalListenSeconds = totalListenSeconds,
        createDays = createDays,
        updatedAtEpochMs = updatedAtEpochMs
    )

    companion object {
        fun fromDomain(profile: UserProfile): UserProfileEntity = UserProfileEntity(
            userId = profile.userId,
            nickname = profile.nickname,
            avatarUrl = profile.avatarUrl,
            backgroundUrl = profile.backgroundUrl,
            signature = profile.signature,
            isVip = profile.vip.isVip,
            vipType = profile.vip.vipType,
            redVipLevel = profile.vip.redVipLevel,
            vipBadgeText = profile.vip.badgeText,
            level = profile.level,
            follows = profile.follows,
            followeds = profile.followeds,
            listenSongs = profile.listenSongs,
            totalListenSeconds = profile.totalListenSeconds,
            createDays = profile.createDays,
            updatedAtEpochMs = profile.updatedAtEpochMs
        )
    }
}

@Entity(tableName = "user_playlists")
data class UserPlaylistEntity(
    @PrimaryKey val playlistId: Long,
    val ownerUserId: Long,
    val name: String,
    val coverUrl: String,
    val trackCount: Int,
    val playCount: Long,
    val creatorName: String,
    val creatorId: Long,
    val description: String?,
    val isSubscribed: Boolean,
    val isLikedPlaylist: Boolean,
    val sortOrder: Int,
    val privacy: Int = 0
) {
    fun toDomain(): PlaylistSummary = PlaylistSummary(
        id = playlistId,
        name = name,
        coverUrl = coverUrl,
        trackCount = trackCount,
        playCount = playCount,
        creatorName = creatorName,
        creatorId = creatorId,
        description = description,
        isSubscribed = isSubscribed,
        isLikedPlaylist = isLikedPlaylist,
        privacy = privacy
    )

    companion object {
        fun fromDomain(ownerUid: Long, summary: PlaylistSummary, order: Int): UserPlaylistEntity =
            UserPlaylistEntity(
                playlistId = summary.id,
                ownerUserId = ownerUid,
                name = summary.name,
                coverUrl = summary.coverUrl,
                trackCount = summary.trackCount,
                playCount = summary.playCount,
                creatorName = summary.creatorName,
                creatorId = summary.creatorId,
                description = summary.description,
                isSubscribed = summary.isSubscribed,
                isLikedPlaylist = summary.isLikedPlaylist,
                sortOrder = order,
                privacy = summary.privacy
            )
    }
}

@Entity(tableName = "liked_track_ids", primaryKeys = ["userId", "trackId"])
data class LikedTrackIdEntity(
    val userId: Long,
    val trackId: Long
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val keyword: String,
    val searchedAtMs: Long
)

@Entity(tableName = "custom_eq_presets")
data class CustomEqPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val gainsCsv: String,
    val bassBoostLevel: Float,
    val virtualizerLevel: Float,
    val createdAtMs: Long
) {
    fun toDomain(): EqPreset = EqPreset(
        id = id,
        name = name,
        bandGainsDb = gainsCsv.split(',').mapNotNull { it.toFloatOrNull() }.let { list ->
            if (list.size == 10) list else List(10) { 0f }
        },
        bassBoostLevel = bassBoostLevel,
        virtualizerLevel = virtualizerLevel,
        isBuiltIn = false
    )

    companion object {
        fun fromDomain(preset: EqPreset): CustomEqPresetEntity = CustomEqPresetEntity(
            id = preset.id,
            name = preset.name,
            gainsCsv = preset.bandGainsDb.joinToString(","),
            bassBoostLevel = preset.bassBoostLevel,
            virtualizerLevel = preset.virtualizerLevel,
            createdAtMs = System.currentTimeMillis()
        )
    }
}

@Entity(tableName = "download_records")
data class DownloadRecordEntity(
    @PrimaryKey val trackId: Long,
    val title: String,
    val artistText: String,
    val albumName: String,
    val coverUrl: String?,
    val qualityLevel: String,
    val format: String,
    val localUri: String,
    val sizeBytes: Long,
    val downloadedAtMs: Long,
    val lyricsJson: String? = null,
    val artistsJson: String? = null
) {
    val quality: AudioQuality get() = AudioQuality.fromApiLevel(qualityLevel)
}
