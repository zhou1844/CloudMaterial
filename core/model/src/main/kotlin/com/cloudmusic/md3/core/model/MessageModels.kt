package com.cloudmusic.md3.core.model

import kotlinx.serialization.Serializable

/** 站内未读消息计数（私信 / 评论 / 点赞与通知） */
@Serializable
data class MessageUnreadCount(
    val privateMsgCount: Int = 0,
    val commentCount: Int = 0,
    val noticeCount: Int = 0
) {
    val total: Int get() = (privateMsgCount + commentCount + noticeCount).coerceAtLeast(0)
}

/** 私信会话摘要 */
@Serializable
data class PrivateConversation(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val lastMsgText: String,
    val lastMsgTimeMs: Long,
    val newMsgCount: Int = 0,
    val isVip: Boolean = false,
    val vipLevel: Int = 0
)

/** 单条私信聊天记录 */
@Serializable
data class PrivateChatMessage(
    val id: Long,
    val fromUserId: Long,
    val fromNickname: String,
    val fromAvatarUrl: String,
    val text: String,
    val timeMs: Long,
    val isFromMe: Boolean
)

/** 收到的评论与回复消息 */
@Serializable
data class ReceivedCommentMessage(
    val id: Long,
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val content: String,
    val beRepliedContent: String = "",
    val resourceName: String = "",
    val songId: Long = 0L,
    val targetCommentId: Long = 0L,
    val parentCommentId: Long = 0L,
    val timeMs: Long = 0L,
    val isVip: Boolean = false,
    val vipLevel: Int = 0
)

/** 收到的点赞与系统通知消息 */
@Serializable
data class ReceivedNoticeMessage(
    val id: Long,
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val actionText: String,
    val detailText: String = "",
    val songId: Long = 0L,
    val songName: String = "",
    val targetCommentId: Long = 0L,
    val parentCommentId: Long = 0L,
    val timeMs: Long = 0L,
    val isLikeNotice: Boolean = false
)
