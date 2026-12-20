package com.cloudmusic.md3.feature.profile

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.cloudmusic.md3.core.model.SavedAccountSession
import com.cloudmusic.md3.core.model.UserProfile
import com.cloudmusic.md3.core.ncm.NcmClient
import com.cloudmusic.md3.core.ncm.api.QrLoginStatus
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class AccountManagerViewModel @Inject constructor(
    private val ncmClient: NcmClient,
    private val accountRepo: AccountRepository
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:account-manager")

    val currentProfile: StateFlow<UserProfile?> = accountRepo.profile
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val savedAccounts: StateFlow<List<SavedAccountSession>> = accountRepo.savedAccounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _switchingUserId = MutableStateFlow<Long?>(null)
    val switchingUserId: StateFlow<Long?> = _switchingUserId.asStateFlow()

    private val _loginState = MutableStateFlow(LoginUiState())
    val loginState: StateFlow<LoginUiState> = _loginState.asStateFlow()

    private var qrPollJob: Job? = null
    private var smsTimerJob: Job? = null

    /** 切换到指定已保存账号 */
    fun switchAccount(account: SavedAccountSession) {
        if (_switchingUserId.value != null) return
        if (currentProfile.value?.userId == account.userId) return
        viewModelScope.launch {
            _switchingUserId.value = account.userId
            accountRepo.switchAccount(account.userId)
                .onSuccess { synced ->
                    DynamicIslandNotifier.post(
                        title = "已切换账号",
                        subtitle = synced.nickname,
                        type = DynamicPillType.SUCCESS,
                        durationMs = 2200L
                    )
                }
                .onFailure { err ->
                    log.w("Switch account failed: ${err.message}")
                    DynamicIslandNotifier.post(
                        title = "切换账号失败",
                        subtitle = err.message ?: "会话可能已过期，请重新登录",
                        type = DynamicPillType.ERROR,
                        durationMs = 2800L
                    )
                }
            _switchingUserId.value = null
        }
    }

    /** 移除已保存账号 */
    fun removeAccount(account: SavedAccountSession) {
        viewModelScope.launch {
            accountRepo.removeAccount(account.userId)
            DynamicIslandNotifier.post(
                title = "已移除账号",
                subtitle = account.nickname,
                type = DynamicPillType.SUCCESS,
                durationMs = 2000L
            )
        }
    }

    /** 打开添加新账号登录弹窗（保留原账号会话，取消时无损恢复） */
    fun openAddAccountSheet() {
        accountRepo.prepareAddAccountSession()
        _loginState.update { it.copy(showLoginSheet = true, message = null) }
        startQrLogin()
    }

    fun closeLoginSheet() {
        qrPollJob?.cancel()
        accountRepo.restoreBackupSessionIfNeeded()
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
                                .onSuccess { synced ->
                                    DynamicIslandNotifier.post("已登录并切换账号", synced.nickname, DynamicPillType.SUCCESS)
                                }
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
            }.onSuccess { synced ->
                _loginState.update { it.copy(isSubmitting = false) }
                DynamicIslandNotifier.post("已登录并切换账号", synced.nickname, DynamicPillType.SUCCESS)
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
                .onSuccess { synced ->
                    _loginState.update { it.copy(isSubmitting = false) }
                    DynamicIslandNotifier.post("已登录并切换账号", synced.nickname, DynamicPillType.SUCCESS)
                    closeLoginSheet()
                }
                .onFailure { err ->
                    ncmClient.httpClient.sessionStore.clearCookies()
                    _loginState.update { it.copy(isSubmitting = false, message = "Cookie 无效或已过期：${err.message}") }
                }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountManagerScreen(
    onBack: () -> Unit,
    viewModel: AccountManagerViewModel = hiltViewModel()
) {
    val currentProfile by viewModel.currentProfile.collectAsStateWithLifecycle()
    val savedAccounts by viewModel.savedAccounts.collectAsStateWithLifecycle()
    val switchingUserId by viewModel.switchingUserId.collectAsStateWithLifecycle()
    val loginState by viewModel.loginState.collectAsStateWithLifecycle()

    var pendingRemoveAccount by remember { mutableStateOf<SavedAccountSession?>(null) }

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
                text = "账户管理",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "共 ${savedAccounts.size} 个账号",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp)
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (savedAccounts.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "暂未保存任何账号",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "点击下方按钮登录网易云账号，支持同时保存多个账号并随时一键切换",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(savedAccounts, key = { it.userId }) { account ->
                    val isCurrent = currentProfile?.userId == account.userId
                    val isSwitching = switchingUserId == account.userId
                    val isVip = account.vipType > 0 || account.redVipLevel > 0

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = if (isCurrent) {
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(enabled = !isCurrent && switchingUserId == null) {
                                viewModel.switchAccount(account)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = sizedNcmImageUrl(account.avatarUrl, 160) ?: account.avatarUrl,
                                contentDescription = account.nickname,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = account.nickname,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isVip) {
                                        VipBadgePill(vipLevel = account.redVipLevel)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (isCurrent) "当前使用中 · UID ${account.userId}" else "点击切换至此账号 · UID ${account.userId}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSwitching) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .padding(horizontal = 8.dp)
                                        .size(22.dp),
                                    strokeWidth = 2.5.dp
                                )
                            } else if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "当前账号",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                            IconButton(
                                onClick = { pendingRemoveAccount = account },
                                enabled = switchingUserId == null
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "移除账号",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Button(
                onClick = { viewModel.openAddAccountSheet() },
                enabled = switchingUserId == null,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("添加 / 登录新账号", fontWeight = FontWeight.Bold)
            }
        }
    }

    pendingRemoveAccount?.let { target ->
        val isCurrent = currentProfile?.userId == target.userId
        AlertDialog(
            onDismissRequest = { pendingRemoveAccount = null },
            title = { Text(if (isCurrent) "退出并移除当前账号" else "移除已保存账号") },
            text = {
                Text(
                    if (isCurrent) "确定要退出并移除账号「${target.nickname}」吗？若列表中有其他账号将自动切换。"
                    else "确定要从本机移除账号「${target.nickname}」的登录会话吗？"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoveAccount = null
                        viewModel.removeAccount(target)
                    }
                ) {
                    Text("确认移除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveAccount = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (loginState.showLoginSheet) {
        ModalBottomSheet(onDismissRequest = { viewModel.closeLoginSheet() }) {
            LoginSheetContent(
                state = loginState,
                onRefreshQr = { viewModel.startQrLogin() },
                onSendSms = { viewModel.sendSmsCode(it) },
                onLoginSms = { p, c -> viewModel.loginWithSms(p, c) },
                onLoginCookie = { viewModel.loginWithCookie(it) }
            )
        }
    }
}
