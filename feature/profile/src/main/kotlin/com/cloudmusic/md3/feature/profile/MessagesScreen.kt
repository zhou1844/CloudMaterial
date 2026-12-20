package com.cloudmusic.md3.feature.profile

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.designsystem.components.VipBadgePill
import com.cloudmusic.md3.core.designsystem.components.sizedNcmImageUrl
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.CommentItem
import com.cloudmusic.md3.core.model.CommentSortType
import com.cloudmusic.md3.core.model.MessageUnreadCount
import com.cloudmusic.md3.core.model.PrivateChatMessage
import com.cloudmusic.md3.core.model.PrivateConversation
import com.cloudmusic.md3.core.model.ReceivedCommentMessage
import com.cloudmusic.md3.core.model.ReceivedNoticeMessage
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/** 独立歌曲评论区状态（支持精准定位目标评论与上一级楼层） */
data class StandaloneCommentState(
    val songId: Long = 0L,
    val songName: String = "",
    val sortType: CommentSortType = CommentSortType.HOT,
    val totalCount: Int = 0,
    val comments: List<CommentItem> = emptyList(),
    val locatedParentCommentId: Long = 0L,
    val locatedTargetCommentId: Long = 0L,
    val hasMore: Boolean = false,
    val nextPageNo: Int = 1,
    val cursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSubmitting: Boolean = false,
    val expandedReplies: Map<Long, List<CommentItem>> = emptyMap(),
    val loadingFloorIds: Set<Long> = emptySet()
)

data class MessagesUiState(
    val isLoading: Boolean = false,
    val unreadCount: MessageUnreadCount = MessageUnreadCount(),
    val conversations: List<PrivateConversation> = emptyList(),
    val comments: List<ReceivedCommentMessage> = emptyList(),
    val notices: List<ReceivedNoticeMessage> = emptyList(),
    val activeChatPeer: PrivateConversation? = null,
    val chatMessages: List<PrivateChatMessage> = emptyList(),
    val isLoadingChat: Boolean = false,
    val isSendingChat: Boolean = false,
    val standaloneComment: StandaloneCommentState? = null,
    val errorMessage: String? = null
)

/** 本地消息已读水位线持久化（按账号隔离，彻底解决已看私信/评论/通知红点回弹） */
internal object MessageReadStore {
    private const val PREFS_NAME = "cloudmusic_msg_read_marks"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun markConversationRead(context: Context, accountUid: Long, peerUid: Long, lastMsgTimeMs: Long) {
        if (accountUid <= 0L || peerUid <= 0L) return
        val key = "conv_${accountUid}_$peerUid"
        val p = prefs(context)
        val watermark = maxOf(lastMsgTimeMs, System.currentTimeMillis(), p.getLong(key, 0L))
        p.edit().putLong(key, watermark).apply()
    }

    fun isConversationRead(context: Context, accountUid: Long, peerUid: Long, lastMsgTimeMs: Long): Boolean {
        if (accountUid <= 0L || peerUid <= 0L) return false
        val watermark = prefs(context).getLong("conv_${accountUid}_$peerUid", 0L)
        return watermark > 0L && lastMsgTimeMs <= watermark
    }

    fun markCommentsRead(context: Context, accountUid: Long, latestTimeMs: Long) {
        if (accountUid <= 0L) return
        val key = "comments_$accountUid"
        val p = prefs(context)
        p.edit().putLong(key, maxOf(latestTimeMs, System.currentTimeMillis(), p.getLong(key, 0L))).apply()
    }

    fun isCommentsRead(context: Context, accountUid: Long, latestTimeMs: Long): Boolean {
        if (accountUid <= 0L) return false
        val watermark = prefs(context).getLong("comments_$accountUid", 0L)
        return watermark > 0L && latestTimeMs <= watermark
    }

    fun markNoticesRead(context: Context, accountUid: Long, latestTimeMs: Long) {
        if (accountUid <= 0L) return
        val key = "notices_$accountUid"
        val p = prefs(context)
        p.edit().putLong(key, maxOf(latestTimeMs, System.currentTimeMillis(), p.getLong(key, 0L))).apply()
    }

    fun isNoticesRead(context: Context, accountUid: Long, latestTimeMs: Long): Boolean {
        if (accountUid <= 0L) return false
        val watermark = prefs(context).getLong("notices_$accountUid", 0L)
        return watermark > 0L && latestTimeMs <= watermark
    }
}

@HiltViewModel
class MessagesViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val ncmClient: NcmClient,
    private val accountRepo: AccountRepository
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:messages")
    private var currentAccountUid: Long = 0L

    private val _uiState = MutableStateFlow(MessagesUiState())
    val uiState: StateFlow<MessagesUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
    }

    fun refreshAll() {
        if (!ncmClient.isLoggedIn) {
            _uiState.update { it.copy(errorMessage = "请先登录账号以查看消息") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val myUid = accountRepo.profile.first()?.userId ?: 0L
            currentAccountUid = myUid
            val rawUnread = runCatching { ncmClient.account.fetchUnreadMessageCount() }.getOrDefault(MessageUnreadCount())
            val rawConvs = runCatching { ncmClient.account.fetchPrivateConversations() }.getOrElse {
                log.w("Fetch private conversations failed: ${it.message}")
                emptyList()
            }
            val convs = rawConvs.map { conv ->
                if (conv.newMsgCount > 0 && MessageReadStore.isConversationRead(appContext, myUid, conv.userId, conv.lastMsgTimeMs)) {
                    conv.copy(newMsgCount = 0)
                } else {
                    conv
                }
            }
            val comments = if (myUid > 0L) {
                runCatching { ncmClient.account.fetchReceivedComments(myUid) }.getOrElse {
                    log.w("Fetch comments messages failed: ${it.message}")
                    emptyList()
                }
            } else emptyList()
            val notices = runCatching { ncmClient.account.fetchReceivedNotices() }.getOrElse {
                log.w("Fetch notice messages failed: ${it.message}")
                emptyList()
            }

            val latestCommentTime = comments.maxOfOrNull { it.timeMs } ?: 0L
            val latestNoticeTime = notices.maxOfOrNull { it.timeMs } ?: 0L
            val effectivePrivateUnread = convs.sumOf { it.newMsgCount.coerceAtLeast(0) }
            val effectiveCommentUnread = if (rawUnread.commentCount > 0 && MessageReadStore.isCommentsRead(appContext, myUid, latestCommentTime)) 0 else rawUnread.commentCount
            val effectiveNoticeUnread = if (rawUnread.noticeCount > 0 && MessageReadStore.isNoticesRead(appContext, myUid, latestNoticeTime)) 0 else rawUnread.noticeCount

            _uiState.update {
                it.copy(
                    isLoading = false,
                    unreadCount = MessageUnreadCount(
                        privateMsgCount = effectivePrivateUnread,
                        commentCount = effectiveCommentUnread,
                        noticeCount = effectiveNoticeUnread
                    ),
                    conversations = convs,
                    comments = comments,
                    notices = notices
                )
            }
        }
    }

    /** 点进私信会话后立刻持久化已读水位并清除红点 */
    fun openChat(peer: PrivateConversation) {
        if (currentAccountUid > 0L) {
            MessageReadStore.markConversationRead(appContext, currentAccountUid, peer.userId, peer.lastMsgTimeMs)
        }
        _uiState.update { cur ->
            val updatedConvs = cur.conversations.map { conv ->
                if (conv.userId == peer.userId) conv.copy(newMsgCount = 0) else conv
            }
            val nextPrivateUnread = updatedConvs.sumOf { it.newMsgCount.coerceAtLeast(0) }
            cur.copy(
                conversations = updatedConvs,
                unreadCount = cur.unreadCount.copy(privateMsgCount = nextPrivateUnread),
                activeChatPeer = peer.copy(newMsgCount = 0),
                chatMessages = emptyList(),
                isLoadingChat = true
            )
        }
        loadChatHistory(peer.userId)
    }

    fun closeChat() {
        _uiState.update { it.copy(activeChatPeer = null, chatMessages = emptyList(), isLoadingChat = false) }
    }

    fun markTabRead(tabIndex: Int) {
        val state = _uiState.value
        when (tabIndex) {
            1 -> {
                val latest = state.comments.maxOfOrNull { it.timeMs } ?: 0L
                MessageReadStore.markCommentsRead(appContext, currentAccountUid, latest)
                _uiState.update { it.copy(unreadCount = it.unreadCount.copy(commentCount = 0)) }
            }
            2 -> {
                val latest = state.notices.maxOfOrNull { it.timeMs } ?: 0L
                MessageReadStore.markNoticesRead(appContext, currentAccountUid, latest)
                _uiState.update { it.copy(unreadCount = it.unreadCount.copy(noticeCount = 0)) }
            }
        }
    }

    private fun loadChatHistory(peerUid: Long) {
        viewModelScope.launch {
            val myUid = accountRepo.profile.first()?.userId ?: 0L
            val msgs = runCatching {
                ncmClient.account.fetchPrivateChatHistory(peerUserId = peerUid, myUserId = myUid)
            }.getOrElse { err ->
                log.w("Fetch chat history failed: ${err.message}")
                DynamicIslandNotifier.post("加载私信失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
                emptyList()
            }
            _uiState.update { it.copy(isLoadingChat = false, chatMessages = msgs) }
        }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        val peer = _uiState.value.activeChatPeer ?: return
        if (text.isEmpty() || _uiState.value.isSendingChat) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingChat = true) }
            runCatching {
                ncmClient.account.sendPrivateTextMessage(peer.userId, text)
            }.onSuccess {
                val myProfile = accountRepo.profile.first()
                val optimistic = PrivateChatMessage(
                    id = System.currentTimeMillis(),
                    fromUserId = myProfile?.userId ?: 0L,
                    fromNickname = myProfile?.nickname ?: "我",
                    fromAvatarUrl = myProfile?.avatarUrl.orEmpty(),
                    text = text,
                    timeMs = System.currentTimeMillis(),
                    isFromMe = true
                )
                _uiState.update {
                    it.copy(
                        isSendingChat = false,
                        chatMessages = it.chatMessages + optimistic
                    )
                }
                loadChatHistory(peer.userId)
            }.onFailure { err ->
                log.e("Send private message failed", err)
                _uiState.update { it.copy(isSendingChat = false) }
                DynamicIslandNotifier.post("发送私信失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
            }
        }
    }

    // ==================== 独立歌曲评论区（不播放/不切歌） ====================

    fun openStandaloneSongComments(
        songId: Long,
        songName: String,
        targetCommentId: Long = 0L,
        parentCommentId: Long = 0L
    ) {
        if (songId <= 0L) {
            DynamicIslandNotifier.post("暂不支持跳转该类型评论", type = DynamicPillType.ERROR, durationMs = 2000L)
            return
        }
        val title = songName.ifBlank { "歌曲评论区" }
        val anchorParentId = if (parentCommentId > 0L) parentCommentId else targetCommentId
        _uiState.update {
            it.copy(
                standaloneComment = StandaloneCommentState(
                    songId = songId,
                    songName = title,
                    sortType = CommentSortType.HOT,
                    locatedParentCommentId = anchorParentId,
                    locatedTargetCommentId = targetCommentId,
                    isLoading = true
                )
            )
        }
        fetchStandaloneComments(
            songId = songId,
            sortType = CommentSortType.HOT,
            reset = true,
            locateParentId = anchorParentId,
            locateTargetId = targetCommentId
        )
    }

    fun closeStandaloneSongComments() {
        _uiState.update { it.copy(standaloneComment = null) }
    }

    fun switchStandaloneSort(sortType: CommentSortType) {
        val cur = _uiState.value.standaloneComment ?: return
        if (cur.sortType == sortType) return
        _uiState.update {
            it.copy(
                standaloneComment = cur.copy(
                    sortType = sortType,
                    comments = emptyList(),
                    isLoading = true,
                    nextPageNo = 1,
                    cursor = null
                )
            )
        }
        fetchStandaloneComments(cur.songId, sortType, reset = true)
    }

    fun loadMoreStandaloneComments() {
        val cur = _uiState.value.standaloneComment ?: return
        if (cur.isLoading || cur.isLoadingMore || !cur.hasMore) return
        fetchStandaloneComments(cur.songId, cur.sortType, reset = false)
    }

    private fun fetchStandaloneComments(
        songId: Long,
        sortType: CommentSortType,
        reset: Boolean,
        locateParentId: Long = 0L,
        locateTargetId: Long = 0L
    ) {
        viewModelScope.launch {
            val snapshot = _uiState.value.standaloneComment ?: return@launch
            val pageNo = if (reset) 1 else snapshot.nextPageNo
            val cursor = if (reset) null else snapshot.cursor
            if (!reset) {
                _uiState.update { it.copy(standaloneComment = it.standaloneComment?.copy(isLoadingMore = true)) }
            }

            // 定位目标评论及其上一级楼层（补全 ownerComment 的 replyCount，自动展开子评论）
            var locatedOwner: CommentItem? = null
            var locatedReplies: List<CommentItem>? = null
            if (reset && locateParentId > 0L) {
                val floorPage = runCatching {
                    ncmClient.comment.fetchCommentFloor(songId, locateParentId, limit = 30)
                }.getOrNull()
                val owner = floorPage?.ownerComment
                if (owner != null) {
                    var mergedReplies = floorPage.replies
                    // 若目标子评论不在第一页且还有更多楼层回复，追拉一页尝试命中目标回复
                    if (locateTargetId > 0L &&
                        locateTargetId != owner.commentId &&
                        mergedReplies.none { it.commentId == locateTargetId } &&
                        floorPage.hasMore &&
                        floorPage.nextTime > 0L
                    ) {
                        val page2 = runCatching {
                            ncmClient.comment.fetchCommentFloor(songId, locateParentId, time = floorPage.nextTime, limit = 30)
                        }.getOrNull()
                        if (page2 != null && page2.replies.isNotEmpty()) {
                            val seen = mergedReplies.map { it.commentId }.toHashSet()
                            mergedReplies = mergedReplies + page2.replies.filter { seen.add(it.commentId) }
                        }
                    }
                    val totalReplies = maxOf(owner.replyCount, floorPage.totalCount, mergedReplies.size)
                    locatedOwner = owner.copy(replyCount = totalReplies)
                    if (mergedReplies.isNotEmpty()) {
                        locatedReplies = mergedReplies
                    }
                } else if (locateTargetId > 0L && locateTargetId != locateParentId) {
                    val fallbackPage = runCatching {
                        ncmClient.comment.fetchCommentFloor(songId, locateTargetId, limit = 20)
                    }.getOrNull()
                    val fbOwner = fallbackPage?.ownerComment
                    if (fbOwner != null) {
                        val totalReplies = maxOf(fbOwner.replyCount, fallbackPage.totalCount, fallbackPage.replies.size)
                        locatedOwner = fbOwner.copy(replyCount = totalReplies)
                        if (fallbackPage.replies.isNotEmpty()) {
                            locatedReplies = fallbackPage.replies
                        }
                    }
                }
            }

            runCatching {
                ncmClient.comment.fetchSongComments(
                    trackId = songId,
                    sortType = sortType,
                    pageNo = pageNo,
                    pageSize = 20,
                    cursor = cursor
                )
            }.onSuccess { page ->
                _uiState.update { state ->
                    val c = state.standaloneComment ?: return@update state
                    if (c.songId != songId || c.sortType != sortType) return@update state
                    val baseList = if (reset) {
                        if (locatedOwner != null) {
                            listOf(locatedOwner) + page.comments.filterNot { it.commentId == locatedOwner.commentId }
                        } else {
                            page.comments
                        }
                    } else {
                        val seen = c.comments.map { it.commentId }.toHashSet()
                        c.comments + page.comments.filter { seen.add(it.commentId) }
                    }
                    val nextExpanded = if (reset && locatedOwner != null && !locatedReplies.isNullOrEmpty()) {
                        c.expandedReplies + (locatedOwner.commentId to locatedReplies)
                    } else {
                        c.expandedReplies
                    }
                    state.copy(
                        standaloneComment = c.copy(
                            totalCount = page.totalCount.coerceAtLeast(baseList.size),
                            comments = baseList,
                            locatedParentCommentId = locatedOwner?.commentId ?: c.locatedParentCommentId,
                            expandedReplies = nextExpanded,
                            hasMore = page.hasMore && page.comments.isNotEmpty(),
                            nextPageNo = pageNo + 1,
                            cursor = page.cursor,
                            isLoading = false,
                            isLoadingMore = false
                        )
                    )
                }
            }.onFailure { err ->
                log.w("Fetch standalone comments failed: ${err.message}")
                _uiState.update { state ->
                    state.copy(
                        standaloneComment = state.standaloneComment?.copy(
                            isLoading = false,
                            isLoadingMore = false
                        )
                    )
                }
                DynamicIslandNotifier.post("加载评论失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
            }
        }
    }

    fun toggleStandaloneCommentLike(comment: CommentItem) {
        val cur = _uiState.value.standaloneComment ?: return
        val nextLiked = !comment.liked
        val nextCount = (comment.likedCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
        _uiState.update { state ->
            val sc = state.standaloneComment ?: return@update state
            state.copy(
                standaloneComment = sc.copy(
                    comments = sc.comments.map {
                        if (it.commentId == comment.commentId) it.copy(liked = nextLiked, likedCount = nextCount) else it
                    },
                    expandedReplies = sc.expandedReplies.mapValues { (_, list) ->
                        list.map {
                            if (it.commentId == comment.commentId) it.copy(liked = nextLiked, likedCount = nextCount) else it
                        }
                    }
                )
            )
        }
        viewModelScope.launch {
            runCatching {
                ncmClient.comment.setCommentLiked(cur.songId, comment.commentId, nextLiked)
            }.onFailure { err ->
                DynamicIslandNotifier.post("点赞操作失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    fun toggleExpandStandaloneFloor(parentCommentId: Long) {
        val cur = _uiState.value.standaloneComment ?: return
        if (cur.expandedReplies.containsKey(parentCommentId)) {
            _uiState.update { state ->
                val sc = state.standaloneComment ?: return@update state
                state.copy(standaloneComment = sc.copy(expandedReplies = sc.expandedReplies - parentCommentId))
            }
            return
        }
        if (parentCommentId in cur.loadingFloorIds) return
        _uiState.update { state ->
            val sc = state.standaloneComment ?: return@update state
            state.copy(standaloneComment = sc.copy(loadingFloorIds = sc.loadingFloorIds + parentCommentId))
        }
        viewModelScope.launch {
            runCatching {
                ncmClient.comment.fetchCommentFloor(cur.songId, parentCommentId)
            }.onSuccess { page ->
                _uiState.update { state ->
                    val sc = state.standaloneComment ?: return@update state
                    state.copy(
                        standaloneComment = sc.copy(
                            expandedReplies = sc.expandedReplies + (parentCommentId to page.replies),
                            loadingFloorIds = sc.loadingFloorIds - parentCommentId
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    val sc = state.standaloneComment ?: return@update state
                    state.copy(standaloneComment = sc.copy(loadingFloorIds = sc.loadingFloorIds - parentCommentId))
                }
                DynamicIslandNotifier.post("加载回复失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    fun submitStandaloneComment(rawText: String, replyTarget: CommentItem?) {
        val text = rawText.trim()
        val cur = _uiState.value.standaloneComment ?: return
        if (text.isEmpty() || cur.isSubmitting) return
        viewModelScope.launch {
            _uiState.update { it.copy(standaloneComment = it.standaloneComment?.copy(isSubmitting = true)) }
            runCatching {
                if (replyTarget != null) {
                    ncmClient.comment.replySongComment(cur.songId, replyTarget.commentId, text)
                } else {
                    ncmClient.comment.postSongComment(cur.songId, text)
                }
            }.onSuccess { created ->
                _uiState.update { state ->
                    val sc = state.standaloneComment ?: return@update state
                    val nextList = if (replyTarget == null && created != null) {
                        listOf(created) + sc.comments
                    } else sc.comments
                    state.copy(
                        standaloneComment = sc.copy(
                            isSubmitting = false,
                            comments = nextList,
                            totalCount = sc.totalCount + 1
                        )
                    )
                }
                DynamicIslandNotifier.post(
                    title = if (replyTarget != null) "回复已发送" else "评论已发布",
                    type = DynamicPillType.SUCCESS,
                    durationMs = 1800L
                )
            }.onFailure { err ->
                _uiState.update { it.copy(standaloneComment = it.standaloneComment?.copy(isSubmitting = false)) }
                DynamicIslandNotifier.post("发送失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
            }
        }
    }
}

@Composable
fun MessagesScreen(
    onBack: () -> Unit,
    onOpenUserProfile: (Long) -> Unit,
    viewModel: MessagesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) } // 0=私信, 1=评论, 2=点赞与通知

    val standalone = state.standaloneComment
    if (standalone != null) {
        BackHandler { viewModel.closeStandaloneSongComments() }
        StandaloneSongCommentsView(
            state = standalone,
            onBack = { viewModel.closeStandaloneSongComments() },
            onSwitchSort = { viewModel.switchStandaloneSort(it) },
            onLoadMore = { viewModel.loadMoreStandaloneComments() },
            onLike = { viewModel.toggleStandaloneCommentLike(it) },
            onToggleFloor = { viewModel.toggleExpandStandaloneFloor(it) },
            onSubmit = { text, target -> viewModel.submitStandaloneComment(text, target) },
            onOpenUser = onOpenUserProfile
        )
        return
    }

    val activePeer = state.activeChatPeer
    if (activePeer != null) {
        BackHandler { viewModel.closeChat() }
        PrivateChatView(
            peer = activePeer,
            messages = state.chatMessages,
            isLoading = state.isLoadingChat,
            isSending = state.isSendingChat,
            onBack = { viewModel.closeChat() },
            onOpenUser = onOpenUserProfile,
            onSend = { viewModel.sendChatMessage(it) }
        )
        return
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
            Text(
                text = "消息中心",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { viewModel.refreshAll() }, enabled = !state.isLoading) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新消息")
            }
        }

        // Pure MD3 严格等高圆角胶囊三段切换
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MessageSegmentTab(
                    label = "私信",
                    badgeCount = state.unreadCount.privateMsgCount,
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                MessageSegmentTab(
                    label = "评论",
                    badgeCount = state.unreadCount.commentCount,
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        viewModel.markTabRead(1)
                    },
                    modifier = Modifier.weight(1f)
                )
                MessageSegmentTab(
                    label = "赞与通知",
                    badgeCount = state.unreadCount.noticeCount,
                    selected = selectedTab == 2,
                    onClick = {
                        selectedTab = 2
                        viewModel.markTabRead(2)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (state.isLoading && state.conversations.isEmpty() && state.comments.isEmpty() && state.notices.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (state.errorMessage != null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(state.errorMessage!!, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            when (selectedTab) {
                0 -> PrivateConversationsList(
                    conversations = state.conversations,
                    onOpenChat = { viewModel.openChat(it) },
                    onOpenUser = onOpenUserProfile
                )
                1 -> ReceivedCommentsList(
                    comments = state.comments,
                    onOpenUser = onOpenUserProfile,
                    onOpenSongComments = { item ->
                        viewModel.openStandaloneSongComments(
                            songId = item.songId,
                            songName = item.resourceName,
                            targetCommentId = item.targetCommentId,
                            parentCommentId = item.parentCommentId
                        )
                    }
                )
                2 -> ReceivedNoticesList(
                    notices = state.notices,
                    onOpenUser = onOpenUserProfile,
                    onOpenSongComments = { item ->
                        viewModel.openStandaloneSongComments(
                            songId = item.songId,
                            songName = item.songName,
                            targetCommentId = item.targetCommentId,
                            parentCommentId = item.parentCommentId
                        )
                    }
                )
            }
        }
    }
}

/** 严格遵循 MD3 Badge 规范：固定 18dp 高度，个位数正圆、多位数规整胶囊 */
@Composable
private fun Md3UnreadBadge(
    count: Int,
    inverted: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (count <= 0) return
    val text = if (count > 99) "99+" else count.toString()
    val container = if (inverted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.error
    val content = if (inverted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onError
    Box(
        modifier = modifier
            .height(18.dp)
            .defaultMinSize(minWidth = 18.dp)
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = if (count < 10) 0.dp else 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            color = content,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun MessageSegmentTab(
    label: String,
    badgeCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (badgeCount > 0) {
                Spacer(Modifier.width(5.dp))
                Md3UnreadBadge(count = badgeCount, inverted = selected)
            }
        }
    }
}

@Composable
private fun PrivateConversationsList(
    conversations: List<PrivateConversation>,
    onOpenChat: (PrivateConversation) -> Unit,
    onOpenUser: (Long) -> Unit
) {
    if (conversations.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无私信会话", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(conversations, key = { it.userId }) { conv ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onOpenChat(conv) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = sizedNcmImageUrl(conv.avatarUrl, 160) ?: conv.avatarUrl,
                        contentDescription = conv.nickname,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { if (conv.userId > 0L) onOpenUser(conv.userId) }
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = conv.nickname,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (conv.isVip) VipBadgePill(vipLevel = conv.vipLevel)
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = conv.lastMsgText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = formatMessageTime(conv.lastMsgTimeMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (conv.newMsgCount > 0) {
                            Spacer(Modifier.height(6.dp))
                            Md3UnreadBadge(count = conv.newMsgCount)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceivedCommentsList(
    comments: List<ReceivedCommentMessage>,
    onOpenUser: (Long) -> Unit,
    onOpenSongComments: (ReceivedCommentMessage) -> Unit
) {
    if (comments.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无收到的评论消息", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(comments, key = { "${it.id}_${it.timeMs}" }) { item ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .then(
                        if (item.songId > 0L) {
                            Modifier.clickable { onOpenSongComments(item) }
                        } else Modifier
                    )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = sizedNcmImageUrl(item.avatarUrl, 140) ?: item.avatarUrl,
                            contentDescription = item.nickname,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { if (item.userId > 0L) onOpenUser(item.userId) }
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.nickname,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .clickable { if (item.userId > 0L) onOpenUser(item.userId) }
                                )
                                if (item.isVip) VipBadgePill(vipLevel = item.vipLevel)
                            }
                            Text(
                                text = formatMessageTime(item.timeMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Comment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (item.beRepliedContent.isNotBlank() || item.resourceName.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (item.songId > 0L) {
                                        Modifier.clickable { onOpenSongComments(item) }
                                    } else Modifier
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    if (item.beRepliedContent.isNotBlank()) {
                                        Text(
                                            text = "我的评论：${item.beRepliedContent}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (item.resourceName.isNotBlank()) {
                                        Text(
                                            text = "来源：${item.resourceName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (item.songId > 0L) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "直达评论区",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceivedNoticesList(
    notices: List<ReceivedNoticeMessage>,
    onOpenUser: (Long) -> Unit,
    onOpenSongComments: (ReceivedNoticeMessage) -> Unit
) {
    if (notices.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无点赞或站内通知", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(notices, key = { "${it.id}_${it.timeMs}" }) { item ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .then(
                        if (item.songId > 0L) {
                            Modifier.clickable { onOpenSongComments(item) }
                        } else Modifier
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    AsyncImage(
                        model = sizedNcmImageUrl(item.avatarUrl, 140) ?: item.avatarUrl,
                        contentDescription = item.nickname,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { if (item.userId > 0L) onOpenUser(item.userId) }
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.nickname,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clickable { if (item.userId > 0L) onOpenUser(item.userId) }
                            )
                            Text(
                                text = item.actionText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (item.isLikeNotice) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                        if (item.detailText.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.detailText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (item.songId > 0L) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = "直达评论区",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = formatMessageTime(item.timeMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                        )
                    }
                    Icon(
                        imageVector = if (item.isLikeNotice) Icons.Rounded.ThumbUp else Icons.Rounded.Notifications,
                        contentDescription = null,
                        tint = if (item.isLikeNotice) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 6.dp, top = 2.dp)
                            .size(18.dp)
                    )
                }
            }
        }
    }
}

/** 独立歌曲评论区（从消息中心直达，不播放、不切歌） */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StandaloneSongCommentsView(
    state: StandaloneCommentState,
    onBack: () -> Unit,
    onSwitchSort: (CommentSortType) -> Unit,
    onLoadMore: () -> Unit,
    onLike: (CommentItem) -> Unit,
    onToggleFloor: (Long) -> Unit,
    onSubmit: (String, CommentItem?) -> Unit,
    onOpenUser: (Long) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<CommentItem?>(null) }
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回消息中心")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.songName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "评论区 (${state.totalCount})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // 最热 / 最新 胶囊切换
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.padding(end = 8.dp)
            ) {
                Row(modifier = Modifier.padding(3.dp)) {
                    listOf(CommentSortType.HOT to "最热", CommentSortType.LATEST to "最新").forEach { (type, label) ->
                        val selected = state.sortType == type
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                                .clickable { onSwitchSort(type) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.isLoading && state.comments.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (state.comments.isEmpty()) {
                Text(
                    text = "暂无评论",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.comments, key = { it.commentId }) { item ->
                        val isLocatedParent = state.locatedParentCommentId > 0L && item.commentId == state.locatedParentCommentId
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isLocatedParent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = if (isLocatedParent) {
                                BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
                            } else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    onClick = { replyTarget = item },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        clipboard.setText(AnnotatedString(item.content))
                                        DynamicIslandNotifier.post("已复制评论", type = DynamicPillType.SUCCESS, durationMs = 1600L)
                                    }
                                )
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AsyncImage(
                                        model = sizedNcmImageUrl(item.author.avatarUrl, 120) ?: item.author.avatarUrl,
                                        contentDescription = item.author.nickname,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .clickable { if (item.author.userId > 0L) onOpenUser(item.author.userId) }
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = item.author.nickname,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .weight(1f, fill = false)
                                                    .clickable { if (item.author.userId > 0L) onOpenUser(item.author.userId) }
                                            )
                                            if (item.author.isVip) VipBadgePill(vipLevel = item.author.vipLevel)
                                        }
                                        Text(
                                            text = item.timeDisplay.ifBlank { formatMessageTime(item.timeMs) },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { onLike(item) }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (item.likedCount > 0) item.likedCount.toString() else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (item.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = if (item.liked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                            contentDescription = "点赞",
                                            tint = if (item.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = item.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val expanded = state.expandedReplies[item.commentId]
                                val loadingFloor = item.commentId in state.loadingFloorIds
                                if (item.replyCount > 0 || !expanded.isNullOrEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = when {
                                            loadingFloor -> "正在加载回复..."
                                            expanded != null -> "收起回复"
                                            else -> "展开 ${item.replyCount} 条回复 ›"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { onToggleFloor(item.commentId) }
                                    )
                                    if (!expanded.isNullOrEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            expanded.forEach { reply ->
                                                val isLocatedReply = state.locatedTargetCommentId > 0L &&
                                                    reply.commentId == state.locatedTargetCommentId
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(
                                                            if (isLocatedReply) {
                                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                                            } else Color.Transparent
                                                        )
                                                        .clickable { replyTarget = reply }
                                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                                ) {
                                                    Text(
                                                        text = reply.author.nickname,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    Text(
                                                        text = reply.content,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.hasMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (state.isLoadingMore) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                } else {
                                    TextButton(onClick = onLoadMore) { Text("加载更多评论") }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 底部 MD3 胶囊评论输入栏
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            replyTarget?.let { target ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "回复 @${target.author.nickname}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "取消回复",
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { replyTarget = null }
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = {
                        Text(if (replyTarget != null) "回复 @${replyTarget!!.author.nickname}..." else "发表评论...")
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.weight(1f)
                )
                FilledIconButton(
                    onClick = {
                        val content = draft
                        val target = replyTarget
                        draft = ""
                        replyTarget = null
                        onSubmit(content, target)
                    },
                    enabled = draft.isNotBlank() && !state.isSubmitting,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送评论")
                }
            }
        }
    }
}

@Composable
private fun PrivateChatView(
    peer: PrivateConversation,
    messages: List<PrivateChatMessage>,
    isLoading: Boolean,
    isSending: Boolean,
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onSend: (String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val reversedMessages = remember(messages) { messages.asReversed() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回私信列表")
            }
            AsyncImage(
                model = sizedNcmImageUrl(peer.avatarUrl, 120) ?: peer.avatarUrl,
                contentDescription = peer.nickname,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { if (peer.userId > 0L) onOpenUser(peer.userId) }
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = peer.nickname,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable { if (peer.userId > 0L) onOpenUser(peer.userId) }
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (isLoading && messages.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(reversedMessages, key = { "${it.id}_${it.timeMs}" }) { msg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (msg.isFromMe) Arrangement.End else Arrangement.Start,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            if (!msg.isFromMe) {
                                AsyncImage(
                                    model = sizedNcmImageUrl(msg.fromAvatarUrl, 100) ?: msg.fromAvatarUrl,
                                    contentDescription = msg.fromNickname,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable { if (msg.fromUserId > 0L) onOpenUser(msg.fromUserId) }
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = 18.dp,
                                    topEnd = 18.dp,
                                    bottomStart = if (msg.isFromMe) 18.dp else 6.dp,
                                    bottomEnd = if (msg.isFromMe) 6.dp else 18.dp
                                ),
                                color = if (msg.isFromMe) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier.widthIn(max = 264.dp)
                            ) {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (msg.isFromMe) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Pure MD3 胶囊输入框
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("发一条私信...") },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.Transparent
                ),
                modifier = Modifier.weight(1f)
            )
            FilledIconButton(
                onClick = {
                    val toSend = draft
                    draft = ""
                    onSend(toSend)
                },
                enabled = draft.isNotBlank() && !isSending,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送私信")
            }
        }
    }
}

private fun formatMessageTime(timeMs: Long): String {
    if (timeMs <= 0L) return ""
    val now = System.currentTimeMillis()
    val diff = now - timeMs
    return when {
        diff < 60_000L -> "刚刚"
        diff < 3_600_000L -> "${diff / 60_000L}分钟前"
        diff < 86_400_000L -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timeMs))
        else -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timeMs))
    }
}
