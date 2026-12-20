package com.cloudmusic.md3.feature.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.audio.ListenTogetherManager
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.download.MediaDownloadManager
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.model.UserProfile
import com.cloudmusic.md3.core.ncm.NcmClient
import com.cloudmusic.md3.core.ncm.api.QrLoginStatus
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class PlayHistoryUiState(
    val isVisible: Boolean = false,
    val isLoading: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val errorMessage: String? = null
)

data class FollowListUiState(
    val isVisible: Boolean = false,
    val title: String = "",
    val isLoading: Boolean = false,
    val users: List<UserProfile> = emptyList(),
    val errorMessage: String? = null
)

data class LoginUiState(
    val showLoginSheet: Boolean = false,
    val qrBitmap: Bitmap? = null,
    val qrStatusText: String = "点击生成登录二维码",
    val smsCountdownSec: Int = 0,
    val isSubmitting: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val ncmClient: NcmClient,
    private val accountRepo: AccountRepository,
    private val accountDao: com.cloudmusic.md3.core.database.dao.AccountDao,
    private val downloadManager: MediaDownloadManager,
    private val listenTogetherManager: ListenTogetherManager,
    val playerController: PlayerController
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:profile")

    val profile: StateFlow<UserProfile?> = accountRepo.profile
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val playlists: StateFlow<List<PlaylistSummary>> = accountRepo.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloadCount: StateFlow<Int> = downloadManager.downloadedRecords
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _loginState = MutableStateFlow(LoginUiState())
    val loginState: StateFlow<LoginUiState> = _loginState.asStateFlow()

    private val _followListState = MutableStateFlow(FollowListUiState())
    val followListState: StateFlow<FollowListUiState> = _followListState.asStateFlow()

    private val _isJoiningTogether = MutableStateFlow(false)
    val isJoiningTogether: StateFlow<Boolean> = _isJoiningTogether.asStateFlow()

    private val _unreadMessageCount = MutableStateFlow(com.cloudmusic.md3.core.model.MessageUnreadCount())
    val unreadMessageCount: StateFlow<com.cloudmusic.md3.core.model.MessageUnreadCount> = _unreadMessageCount.asStateFlow()

    /** 通过分享链接（支持带中文口令）或房间号加入好友一起听房间 */
    fun joinListenTogetherByLink(rawInput: String, onJoined: () -> Unit = {}) {
        val text = rawInput.trim()
        if (text.isEmpty() || _isJoiningTogether.value) return
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后即可加入一起听", DynamicPillType.ERROR)
            return
        }
        viewModelScope.launch {
            _isJoiningTogether.value = true
            listenTogetherManager.joinRoomFromText(text)
                .onSuccess { room ->
                    DynamicIslandNotifier.post(
                        title = "已加入一起听房间",
                        subtitle = "房间号 ${room.roomId}",
                        type = DynamicPillType.SUCCESS,
                        durationMs = 2400L
                    )
                    onJoined()
                }
                .onFailure { err ->
                    log.w("Join listen together failed: ${err.message}")
                    DynamicIslandNotifier.post(
                        title = "加入一起听失败",
                        subtitle = err.message ?: "请检查链接或房间号是否有效",
                        type = DynamicPillType.ERROR,
                        durationMs = 3000L
                    )
                }
            _isJoiningTogether.value = false
        }
    }

    /** 本机离线听歌历史记录 */
    val localPlayHistory: StateFlow<List<Track>> = playerController.playHistory

    private var qrPollJob: Job? = null
    private var smsTimerJob: Job? = null

    init {
        if (ncmClient.isLoggedIn) {
            refreshAccount()
        }
    }

    fun refreshUnreadMessages() {
        viewModelScope.launch {
            val uid = profile.value?.userId ?: 0L
            if (ncmClient.isLoggedIn && uid > 0L) {
                val rawUnread = runCatching {
                    ncmClient.account.fetchUnreadMessageCount()
                }.getOrDefault(com.cloudmusic.md3.core.model.MessageUnreadCount())
                val convs = runCatching { ncmClient.account.fetchPrivateConversations(limit = 30) }.getOrDefault(emptyList())
                val effectivePrivate = convs.sumOf { conv ->
                    if (conv.newMsgCount > 0 && MessageReadStore.isConversationRead(appContext, uid, conv.userId, conv.lastMsgTimeMs)) {
                        0
                    } else {
                        conv.newMsgCount.coerceAtLeast(0)
                    }
                }
                val effectiveComment = if (rawUnread.commentCount > 0 && MessageReadStore.isCommentsRead(appContext, uid, 0L)) 0 else rawUnread.commentCount
                val effectiveNotice = if (rawUnread.noticeCount > 0 && MessageReadStore.isNoticesRead(appContext, uid, 0L)) 0 else rawUnread.noticeCount
                _unreadMessageCount.value = com.cloudmusic.md3.core.model.MessageUnreadCount(
                    privateMsgCount = effectivePrivate,
                    commentCount = effectiveComment,
                    noticeCount = effectiveNotice
                )
            } else {
                _unreadMessageCount.value = com.cloudmusic.md3.core.model.MessageUnreadCount()
            }
        }
    }

    fun refreshAccount() {
        viewModelScope.launch {
            _isRefreshing.value = true
            accountRepo.syncAccountFromServer()
                .onFailure { log.w("Account refresh failed: ${it.message}") }
            if (ncmClient.isLoggedIn) {
                _unreadMessageCount.value = runCatching {
                    ncmClient.account.fetchUnreadMessageCount()
                }.getOrDefault(com.cloudmusic.md3.core.model.MessageUnreadCount())
            } else {
                _unreadMessageCount.value = com.cloudmusic.md3.core.model.MessageUnreadCount()
            }
            _isRefreshing.value = false
        }
    }

    /** 创建新歌单（支持公开/隐私与可选自定义封面）并刷新账户歌单列表 */
    fun createPlaylist(name: String, isPrivate: Boolean, coverJpegBytes: ByteArray?) {
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后可创建歌单", DynamicPillType.ERROR)
            return
        }
        viewModelScope.launch {
            DynamicIslandNotifier.post(
                title = if (isPrivate) "正在创建隐私歌单" else "正在创建公开歌单",
                subtitle = name,
                type = DynamicPillType.UPLOAD_START,
                durationMs = 2400L
            )
            runCatching {
                ncmClient.account.createPlaylist(name, isPrivate, coverJpegBytes)
            }.onSuccess { created ->
                DynamicIslandNotifier.post(
                    title = if (isPrivate) "隐私歌单创建成功" else "公开歌单创建成功",
                    subtitle = created.name,
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2400L
                )
                refreshAccount()
            }.onFailure { err ->
                log.e("Create playlist failed", err)
                DynamicIslandNotifier.post("创建歌单失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 删除自建歌单或取消收藏他人歌单 */
    fun deletePlaylist(playlist: PlaylistSummary) {
        if (!ncmClient.isLoggedIn || playlist.id <= 0L || playlist.isLikedPlaylist) return
        val isOwn = !playlist.isSubscribed && playlist.creatorId == profile.value?.userId
        viewModelScope.launch {
            runCatching {
                if (isOwn) {
                    ncmClient.account.deletePlaylist(playlist.id)
                } else {
                    ncmClient.account.unsubscribePlaylist(playlist.id)
                }
                accountDao.deletePlaylistById(playlist.id)
            }.onSuccess {
                DynamicIslandNotifier.post(
                    title = if (isOwn) "已删除歌单" else "已取消收藏歌单",
                    subtitle = playlist.name,
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2200L
                )
                refreshAccount()
            }.onFailure { err ->
                log.e("Delete playlist failed", err)
                DynamicIslandNotifier.post(
                    title = if (isOwn) "删除歌单失败" else "取消收藏失败",
                    subtitle = err.message ?: "请稍后重试",
                    type = DynamicPillType.ERROR
                )
            }
        }
    }

    /** 保存高清用户头像至系统相册 */
    fun saveUserAvatar() {
        val user = profile.value ?: return
        val url = user.avatarUrl.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            DynamicIslandNotifier.post("开始保存头像", user.nickname, DynamicPillType.DOWNLOAD_START, durationMs = 1800L)
            downloadManager.downloadImageToGallery(
                imageUrl = url,
                fileNamePrefix = "${user.nickname}_avatar",
                notifyTitle = "高清头像已保存至相册"
            ).onSuccess {
                DynamicIslandNotifier.post("高清头像已保存至相册", user.nickname, DynamicPillType.SUCCESS)
            }.onFailure { err ->
                DynamicIslandNotifier.post("保存头像失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 上传裁剪后的用户头像至网易云账户 */
    fun updateUserAvatarBytes(jpegBytes: ByteArray) {
        if (!ncmClient.isLoggedIn) return
        viewModelScope.launch {
            DynamicIslandNotifier.post("正在更换账号头像", type = DynamicPillType.UPLOAD_START, durationMs = 2800L)
            runCatching {
                ncmClient.account.updateUserAvatar(jpegBytes)
            }.onSuccess {
                DynamicIslandNotifier.post("账号头像已更新", type = DynamicPillType.SUCCESS)
                refreshAccount()
            }.onFailure { err ->
                log.e("Update user avatar failed", err)
                DynamicIslandNotifier.post("更换头像失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 打开「我的关注」列表弹窗 */
    fun openFollowsList() {
        val uid = profile.value?.userId ?: return
        _followListState.value = FollowListUiState(isVisible = true, title = "我的关注", isLoading = true)
        viewModelScope.launch {
            runCatching { ncmClient.account.fetchUserFollows(uid) }
                .onSuccess { list ->
                    _followListState.update { it.copy(isLoading = false, users = list) }
                }
                .onFailure { err ->
                    log.w("Fetch follows failed: ${err.message}")
                    _followListState.update { it.copy(isLoading = false, errorMessage = err.message ?: "加载失败") }
                }
        }
    }

    /** 打开「我的粉丝」列表弹窗 */
    fun openFollowedsList() {
        val uid = profile.value?.userId ?: return
        _followListState.value = FollowListUiState(isVisible = true, title = "我的粉丝", isLoading = true)
        viewModelScope.launch {
            runCatching { ncmClient.account.fetchUserFolloweds(uid) }
                .onSuccess { list ->
                    _followListState.update { it.copy(isLoading = false, users = list) }
                }
                .onFailure { err ->
                    log.w("Fetch followeds failed: ${err.message}")
                    _followListState.update { it.copy(isLoading = false, errorMessage = err.message ?: "加载失败") }
                }
        }
    }

    fun closeFollowList() {
        _followListState.update { it.copy(isVisible = false) }
    }

    fun clearLocalPlayHistory() {
        playerController.clearPlayHistory()
        DynamicIslandNotifier.post("已清空本地历史记录", type = DynamicPillType.SUCCESS, durationMs = 1800L)
    }

    fun playHistoryTrack(index: Int) {
        val list = localPlayHistory.value
        if (index in list.indices) {
            playerController.playTracks(list, index)
        }
    }

    fun openLoginSheet() {
        _loginState.update { it.copy(showLoginSheet = true, message = null) }
        startQrLogin()
    }

    fun closeLoginSheet() {
        qrPollJob?.cancel()
        _loginState.update { it.copy(showLoginSheet = false) }
    }

    fun startQrLogin() {
        qrPollJob?.cancel()
        qrPollJob = viewModelScope.launch {
            _loginState.update { it.copy(qrStatusText = "正在生成二维码...", qrBitmap = null, message = null) }
            try {
                val key = ncmClient.auth.createQrKey()
                val url = ncmClient.auth.buildQrLoginUrl(key)
                val bmp = withContext(Dispatchers.Default) { generateQrBitmap(url, 512) }
                _loginState.update { it.copy(qrBitmap = bmp, qrStatusText = "请使用网易云音乐 App 扫码登录") }

                while (isActive) {
                    delay(2000L)
                    val poll = ncmClient.auth.pollQrStatus(key)
                    when (poll.status) {
                        QrLoginStatus.WAITING -> Unit
                        QrLoginStatus.CONFIRMING -> {
                            _loginState.update { it.copy(qrStatusText = "已扫码，请在手机上点击确认") }
                        }
                        QrLoginStatus.EXPIRED -> {
                            _loginState.update { it.copy(qrStatusText = "二维码已过期，点击重新生成") }
                            break
                        }
                        QrLoginStatus.SUCCESS -> {
                            _loginState.update { it.copy(qrStatusText = "登录成功，正在同步账户数据...") }
                            accountRepo.syncAccountFromServer()
                            closeLoginSheet()
                            break
                        }
                        QrLoginStatus.UNKNOWN -> Unit
                    }
                }
            } catch (t: Throwable) {
                log.e("QR login flow failed", t)
                _loginState.update { it.copy(qrStatusText = "二维码加载失败：${t.message}") }
            }
        }
    }

    fun sendSmsCode(phone: String) {
        if (phone.length < 7) {
            _loginState.update { it.copy(message = "请输入有效的手机号") }
            return
        }
        viewModelScope.launch {
            _loginState.update { it.copy(isSubmitting = true, message = null) }
            runCatching { ncmClient.auth.sendSmsCaptcha(phone.trim()) }
                .onSuccess {
                    _loginState.update { it.copy(isSubmitting = false, message = "验证码已发送", smsCountdownSec = 60) }
                    startSmsCountdown()
                }
                .onFailure { err ->
                    _loginState.update { it.copy(isSubmitting = false, message = err.message ?: "发送验证码失败") }
                }
        }
    }

    fun loginWithSms(phone: String, captcha: String) {
        if (phone.isBlank() || captcha.isBlank()) {
            _loginState.update { it.copy(message = "请填写手机号与验证码") }
            return
        }
        viewModelScope.launch {
            _loginState.update { it.copy(isSubmitting = true, message = null) }
            runCatching {
                ncmClient.auth.loginByPhoneCaptcha(phone.trim(), captcha.trim())
                accountRepo.syncAccountFromServer().getOrThrow()
            }.onSuccess {
                _loginState.update { it.copy(isSubmitting = false) }
                closeLoginSheet()
            }.onFailure { err ->
                _loginState.update { it.copy(isSubmitting = false, message = err.message ?: "验证码登录失败") }
            }
        }
    }

    fun loginWithCookie(rawCookie: String) {
        if (rawCookie.isBlank()) {
            _loginState.update { it.copy(message = "请粘贴 MUSIC_U 或完整 Cookie") }
            return
        }
        viewModelScope.launch {
            _loginState.update { it.copy(isSubmitting = true, message = null) }
            ncmClient.auth.importCookie(rawCookie)
            accountRepo.syncAccountFromServer()
                .onSuccess {
                    _loginState.update { it.copy(isSubmitting = false) }
                    closeLoginSheet()
                }
                .onFailure { err ->
                    ncmClient.auth.logout()
                    _loginState.update { it.copy(isSubmitting = false, message = "Cookie 无效或已过期：${err.message}") }
                }
        }
    }

    fun logout() {
        viewModelScope.launch {
            accountRepo.logout()
        }
    }

    private fun startSmsCountdown() {
        smsTimerJob?.cancel()
        smsTimerJob = viewModelScope.launch {
            var sec = 60
            while (sec > 0 && isActive) {
                delay(1000L)
                sec--
                _loginState.update { it.copy(smsCountdownSec = sec) }
            }
        }
    }

    private fun generateQrBitmap(content: String, sizePx: Int): Bitmap {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
        return bmp
    }
}
