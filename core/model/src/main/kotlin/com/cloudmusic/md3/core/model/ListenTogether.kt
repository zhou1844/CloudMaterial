package com.cloudmusic.md3.core.model

import kotlinx.serialization.Serializable

/** 一起听房间成员信息 */
@Serializable
data class ListenTogetherMember(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String = ""
)

/** 网易云官方「一起听」房间状态 */
@Serializable
data class ListenTogetherRoom(
    val roomId: String,
    val inviterId: Long = 0L,
    val songId: Long = 0L,
    val status: String = "WAIT",
    val members: List<ListenTogetherMember> = emptyList(),
    val matchedDurationSec: Long = 0L
) {
    val shareUrl: String
        get() = "https://st.music.163.com/listen-together/share/?songId=$songId&roomId=$roomId&inviterId=$inviterId"
}

/** 一起听房间实时播放同步信息 */
@Serializable
data class ListenTogetherPlayInfo(
    val roomId: String,
    val songId: Long = 0L,
    val isPlaying: Boolean = false,
    val progressMs: Long = 0L,
    val clientSeq: Long = 0L
)
