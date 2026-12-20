package com.cloudmusic.md3.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class CommentSortType(val apiValue: Int, val label: String) {
    HOT(2, "最热"),
    LATEST(3, "最新")
}

@Serializable
data class CommentAuthor(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val isVip: Boolean = false,
    val vipLevel: Int = 0
)

@Serializable
data class CommentItem(
    val commentId: Long,
    val author: CommentAuthor,
    val content: String,
    val timeMs: Long,
    val timeDisplay: String,
    val likedCount: Int,
    val liked: Boolean,
    val replyCount: Int = 0,
    val ipLocation: String? = null,
    val repliedTo: CommentAuthor? = null,
    val repliedContent: String? = null,
    val repliedCommentId: Long? = null
)

@Serializable
data class CommentPage(
    val totalCount: Int,
    val hasMore: Boolean,
    val cursor: String? = null,
    val comments: List<CommentItem>
)

@Serializable
data class CommentFloorPage(
    val totalCount: Int,
    val hasMore: Boolean,
    val nextTime: Long = -1L,
    val ownerComment: CommentItem? = null,
    val replies: List<CommentItem> = emptyList()
)

@Serializable
data class AlbumDetail(
    val id: Long,
    val name: String,
    val coverUrl: String,
    val artistName: String,
    val publishTimeMs: Long = 0L,
    val description: String = "",
    val tracks: List<Track> = emptyList()
)

@Serializable
enum class SearchType(val apiCode: Int, val label: String) {
    SONGS(1, "单曲"),
    PLAYLISTS(1000, "歌单"),
    ARTISTS(100, "歌手"),
    ALBUMS(10, "专辑"),
    USERS(1002, "用户")
}

@Serializable
data class UserSummary(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val signature: String = "",
    val isVip: Boolean = false
)

@Serializable
data class ArtistDetail(
    val id: Long,
    val name: String,
    val avatarUrl: String,
    val briefDesc: String = "",
    val musicCount: Int = 0,
    val albumCount: Int = 0,
    val hotTracks: List<Track> = emptyList()
)

@Serializable
data class HotSearchItem(
    val keyword: String,
    val score: Int = 0,
    val content: String = "",
    val iconType: Int = 0
)

@Serializable
data class SearchResult(
    val tracks: List<Track> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
    val artists: List<ArtistRef> = emptyList(),
    val albums: List<AlbumRef> = emptyList(),
    val users: List<UserSummary> = emptyList(),
    val totalCount: Int = 0,
    val hasMore: Boolean = false
)
