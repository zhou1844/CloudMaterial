package com.cloudmusic.md3.feature.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.cloudmusic.md3.core.designsystem.components.FrostedCard
import com.cloudmusic.md3.core.designsystem.components.CreatePlaylistDialog
import com.cloudmusic.md3.core.designsystem.components.ImageCropDialog
import com.cloudmusic.md3.core.designsystem.components.SectionHeader
import com.cloudmusic.md3.core.designsystem.components.TrackRowItem
import com.cloudmusic.md3.core.designsystem.components.VipBadgePill
import androidx.compose.foundation.lazy.itemsIndexed
import com.cloudmusic.md3.core.model.UserProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onOpenPlaylist: (Long) -> Unit,
    onOpenDailyRecommend: () -> Unit,
    onOpenCloudDisk: () -> Unit,
    onOpenDownloads: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenDevTools: () -> Unit,
    onOpenUserProfile: (Long) -> Unit = {},
    onOpenPlayer: () -> Unit = {},
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloadCount by viewModel.downloadCount.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val loginState by viewModel.loginState.collectAsStateWithLifecycle()
    val followListState by viewModel.followListState.collectAsStateWithLifecycle()
    val isJoiningTogether by viewModel.isJoiningTogether.collectAsStateWithLifecycle()
    val localHistory by viewModel.localPlayHistory.collectAsStateWithLifecycle()
    val playerState by viewModel.playerController.playerState.collectAsStateWithLifecycle()

    val likedPlaylist = playlists.firstOrNull { it.isLikedPlaylist }
    val otherPlaylists = playlists.filterNot { it.isLikedPlaylist }
    val createdPlaylists = otherPlaylists.filter { !it.isSubscribed && it.creatorId == profile?.userId }
    val subscribedPlaylists = otherPlaylists.filter { it.isSubscribed || it.creatorId != profile?.userId }
    var showAvatarMenuSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showJoinTogetherSheet by remember { mutableStateOf(false) }
    var pendingDeletePlaylist by remember { mutableStateOf<com.cloudmusic.md3.core.model.PlaylistSummary?>(null) }
    var pendingCropAvatarUri by remember { mutableStateOf<Uri?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) pendingCropAvatarUri = uri
    }

    // 顶部下拉刷新（不再在个人页放置手动刷新与调试按钮）
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { if (profile != null) viewModel.refreshAccount() },
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 168.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "我的",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row {
                        IconButton(onClick = { showJoinTogetherSheet = true }) {
                            Icon(Icons.Rounded.Headphones, contentDescription = "输入链接加入一起听")
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Rounded.Settings, contentDescription = "设置")
                        }
                        if (profile != null) {
                            IconButton(onClick = { viewModel.logout() }) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "退出登录")
                            }
                        }
                    }
                }
            }

        // 账户信息卡片
        item {
            if (profile == null) {
                LoggedOutBanner(
                    onLoginClick = { viewModel.openLoginSheet() },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            } else {
                AccountProfileCard(
                    profile = profile!!,
                    isRefreshing = isRefreshing,
                    historyCount = localHistory.size,
                    onAvatarClick = { showAvatarMenuSheet = true },
                    onFollowsClick = { viewModel.openFollowsList() },
                    onFollowedsClick = { viewModel.openFollowedsList() },
                    onHistoryClick = { showHistorySheet = true },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Quick Entry Grid (我喜欢的音乐 / 每日推荐 / 音乐网盘 / 本地下载)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickFeatureTile(
                    icon = Icons.Rounded.Favorite,
                    iconTint = Color(0xFFFF4D6D),
                    title = "我喜欢的音乐",
                    subtitle = likedPlaylist?.let { "${it.trackCount} 首" } ?: "登录后同步",
                    onClick = {
                        if (likedPlaylist != null) onOpenPlaylist(likedPlaylist.id)
                        else viewModel.openLoginSheet()
                    },
                    modifier = Modifier.weight(1f)
                )
                QuickFeatureTile(
                    icon = Icons.Rounded.Today,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = "专属每日推荐",
                    subtitle = "每日定制",
                    onClick = {
                        if (profile != null) onOpenDailyRecommend() else viewModel.openLoginSheet()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickFeatureTile(
                    icon = Icons.Rounded.Cloud,
                    iconTint = Color(0xFF42A5F5),
                    title = "音乐网盘",
                    subtitle = "云端曲库",
                    onClick = {
                        if (profile != null) onOpenCloudDisk() else viewModel.openLoginSheet()
                    },
                    modifier = Modifier.weight(1f)
                )
                QuickFeatureTile(
                    icon = Icons.Rounded.DownloadDone,
                    iconTint = Color(0xFF66BB6A),
                    title = "本地已下载",
                    subtitle = "$downloadCount 首离线",
                    onClick = onOpenDownloads,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (profile != null) {
            item {
                Spacer(Modifier.height(10.dp))
                SectionHeader(
                    title = "创建的歌单",
                    subtitle = "共 ${createdPlaylists.size} 个",
                    actionText = "+ 新建歌单",
                    onActionClick = { showCreatePlaylistDialog = true }
                )
            }
            if (createdPlaylists.isEmpty()) {
                item {
                    Text(
                        text = "还没有自建歌单，点击右上角「+ 新建歌单」创建一个吧",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            } else {
                items(createdPlaylists, key = { "created_${it.id}" }) { pl ->
                    ProfilePlaylistRow(
                        playlist = pl,
                        isOwner = true,
                        onOpen = { onOpenPlaylist(pl.id) },
                        onDelete = { pendingDeletePlaylist = pl }
                    )
                }
            }

            if (subscribedPlaylists.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(14.dp))
                    SectionHeader(
                        title = "收藏的歌单",
                        subtitle = "共 ${subscribedPlaylists.size} 个"
                    )
                }
                items(subscribedPlaylists, key = { "subscribed_${it.id}" }) { pl ->
                    ProfilePlaylistRow(
                        playlist = pl,
                        isOwner = false,
                        onOpen = { onOpenPlaylist(pl.id) },
                        onDelete = { pendingDeletePlaylist = pl }
                    )
                }
            }
        }
        }
    }

    // 右上角入口：输入链接加入好友一起听房间
    if (showJoinTogetherSheet) {
        var joinInput by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showJoinTogetherSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "加入好友一起听",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "直接粘贴网易云一起听分享文案（可含中文）或房间号，将自动提取链接并同步进入播放页。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = joinInput,
                    onValueChange = { joinInput = it },
                    label = { Text("分享链接或房间号") },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val input = joinInput
                        viewModel.joinListenTogetherByLink(input) {
                            showJoinTogetherSheet = false
                            onOpenPlayer()
                        }
                    },
                    enabled = joinInput.isNotBlank() && !isJoiningTogether,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isJoiningTogether) "正在加入房间..." else "加入一起听")
                }
            }
        }
    }

    pendingDeletePlaylist?.let { target ->
        val isOwn = !target.isSubscribed && target.creatorId == profile?.userId
        AlertDialog(
            onDismissRequest = { pendingDeletePlaylist = null },
            title = { Text(if (isOwn) "删除歌单" else "取消收藏歌单") },
            text = {
                Text(
                    if (isOwn) "确定要永久删除歌单「${target.name}」吗？此操作无法撤销。"
                    else "确定要取消收藏歌单「${target.name}」吗？"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeletePlaylist = null
                        viewModel.deletePlaylist(target)
                    }
                ) {
                    Text(if (isOwn) "确认删除" else "确认取消", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletePlaylist = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (showCreatePlaylistDialog) {
        var newPlCoverBytes by remember { mutableStateOf<ByteArray?>(null) }
        var pendingPlCropUri by remember { mutableStateOf<Uri?>(null) }
        val newPlCoverPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            if (uri != null) pendingPlCropUri = uri
        }
        CreatePlaylistDialog(
            selectedCoverBytes = newPlCoverBytes,
            onPickCoverClick = { newPlCoverPicker.launch("image/*") },
            onDismiss = { showCreatePlaylistDialog = false },
            onCreate = { name, isPrivate ->
                showCreatePlaylistDialog = false
                viewModel.createPlaylist(name, isPrivate, newPlCoverBytes)
            }
        )
        pendingPlCropUri?.let { uri ->
            ImageCropDialog(
                imageUri = uri,
                title = "裁剪歌单封面",
                circularOverlay = false,
                onDismiss = { pendingPlCropUri = null },
                onConfirmCropped = { bytes ->
                    pendingPlCropUri = null
                    newPlCoverBytes = bytes
                }
            )
        }
    }

    // 本机离线听歌历史记录弹窗（播一首记一首，纯本机记录）
    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "历史记录 (${localHistory.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (localHistory.isNotEmpty()) {
                        TextButton(onClick = { viewModel.clearLocalPlayHistory() }) {
                            Text("清空")
                        }
                    }
                }
                if (localHistory.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "本机暂无播放历史，听过的歌曲会自动记录在这里",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(460.dp)
                    ) {
                        itemsIndexed(localHistory, key = { idx, t -> "${idx}_${t.id}" }) { idx, track ->
                            TrackRowItem(
                                track = track,
                                index = idx,
                                isActive = playerState.currentTrack?.id == track.id,
                                onClick = { viewModel.playHistoryTrack(idx) }
                            )
                        }
                    }
                }
            }
        }
    }

    // 关注 / 粉丝列表弹窗（点击进入对方主页）
    if (followListState.isVisible) {
        ModalBottomSheet(onDismissRequest = { viewModel.closeFollowList() }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "${followListState.title} (${followListState.users.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                )
                when {
                    followListState.isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    followListState.users.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = followListState.errorMessage ?: "暂无数据",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(420.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(followListState.users, key = { it.userId }) { user ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            viewModel.closeFollowList()
                                            onOpenUserProfile(user.userId)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = user.avatarUrl,
                                        contentDescription = user.nickname,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = user.nickname,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (user.vip.isVip) {
                                                Spacer(Modifier.width(6.dp))
                                                VipBadgePill(text = user.vip.badgeText, vipLevel = user.vip.redVipLevel)
                                            }
                                        }
                                        if (user.signature.isNotBlank()) {
                                            Text(
                                                text = user.signature,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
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
    }

    if (showAvatarMenuSheet && profile != null) {
        ModalBottomSheet(onDismissRequest = { showAvatarMenuSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "个人头像",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                )
                if (profile!!.avatarUrl.isNotBlank()) {
                    ListItem(
                        leadingContent = { Icon(Icons.Rounded.Download, contentDescription = null) },
                        headlineContent = { Text("保存高清头像到相册") },
                        supportingContent = { Text("保存原图至 Pictures/CloudMaterial") },
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                showAvatarMenuSheet = false
                                viewModel.saveUserAvatar()
                            }
                    )
                }
                ListItem(
                    leadingContent = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                    headlineContent = { Text("更换账号头像") },
                    supportingContent = { Text("从相册选图并裁剪后同步至网易云账户") },
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            showAvatarMenuSheet = false
                            avatarPicker.launch("image/*")
                        }
                )
            }
        }
    }

    pendingCropAvatarUri?.let { uri ->
        ImageCropDialog(
            imageUri = uri,
            title = "裁剪个人头像",
            circularOverlay = true,
            outputSizePx = 720,
            onDismiss = { pendingCropAvatarUri = null },
            onConfirmCropped = { jpegBytes ->
                pendingCropAvatarUri = null
                viewModel.updateUserAvatarBytes(jpegBytes)
            }
        )
    }

    if (loginState.showLoginSheet) {
        ModalBottomSheet(onDismissRequest = { viewModel.closeLoginSheet() }) {
            LoginSheetContent(
                state = loginState,
                onRefreshQr = { viewModel.startQrLogin() },
                onSendSms = { viewModel.sendSmsCode(it) },
                onLoginSms = { phone, code -> viewModel.loginWithSms(phone, code) },
                onLoginCookie = { viewModel.loginWithCookie(it) }
            )
        }
    }
}

@Composable
private fun LoggedOutBanner(
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FrostedCard(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text("登录网易云音乐账号", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                "支持官方 App 扫码、手机验证码与 Cookie 导入，登录后自动持久化同步 VIP 状态、歌单、喜欢的音乐、网盘与听歌记录。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Button(onClick = onLoginClick) {
                Text("立即登录")
            }
        }
    }
}

@Composable
private fun AccountProfileCard(
    profile: UserProfile,
    isRefreshing: Boolean,
    historyCount: Int,
    onAvatarClick: () -> Unit,
    onFollowsClick: () -> Unit,
    onFollowedsClick: () -> Unit,
    onHistoryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FrostedCard(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp)) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = profile.avatarUrl,
                    contentDescription = profile.nickname,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(onClick = onAvatarClick)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = profile.nickname,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (profile.vip.isVip) {
                            Spacer(Modifier.width(8.dp))
                            VipBadgePill(text = profile.vip.badgeText, vipLevel = profile.vip.redVipLevel)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = profile.signature.ifBlank { "村龄 ${profile.createDays / 365} 年 · Lv.${profile.level}" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isRefreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatCell(value = "${profile.follows}", label = "关注", onClick = onFollowsClick)
                StatCell(value = "${profile.followeds}", label = "粉丝", onClick = onFollowedsClick)
                StatCell(value = "Lv.${profile.level}", label = "等级")
                StatCell(
                    value = "$historyCount",
                    label = "历史记录",
                    onClick = onHistoryClick
                )
            }
        }
    }
}

@Composable
private fun StatCell(value: String, label: String, onClick: (() -> Unit)? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun QuickFeatureTile(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FrostedCard(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(14.dp)
        ) {
            Icon(icon, contentDescription = title, tint = iconTint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LoginSheetContent(
    state: LoginUiState,
    onRefreshQr: () -> Unit,
    onSendSms: (String) -> Unit,
    onLoginSms: (String, String) -> Unit,
    onLoginCookie: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var phone by remember { mutableStateOf("") }
    var captcha by remember { mutableStateOf("") }
    var rawCookie by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("登录网易云音乐", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("扫码登录") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("手机验证码") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("导入 Cookie") })
        }
        Spacer(Modifier.height(18.dp))

        when (selectedTab) {
            0 -> {
                if (state.qrBitmap != null) {
                    Image(
                        bitmap = state.qrBitmap.asImageBitmap(),
                        contentDescription = "扫码登录二维码",
                        modifier = Modifier
                            .size(200.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onRefreshQr)
                    )
                } else {
                    Box(modifier = Modifier.size(200.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(state.qrStatusText, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onRefreshQr) { Text("刷新二维码") }
            }
            1 -> {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("手机号") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = captcha,
                        onValueChange = { captcha = it },
                        label = { Text("短信验证码") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { onSendSms(phone) },
                        enabled = state.smsCountdownSec == 0 && !state.isSubmitting
                    ) {
                        Text(if (state.smsCountdownSec > 0) "${state.smsCountdownSec}s" else "获取验证码")
                    }
                }
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { onLoginSms(phone, captcha) },
                    enabled = !state.isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (state.isSubmitting) "登录中..." else "验证码登录")
                }
            }
            2 -> {
                OutlinedTextField(
                    value = rawCookie,
                    onValueChange = { rawCookie = it },
                    label = { Text("粘贴 MUSIC_U 或完整 Cookie") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { onLoginCookie(rawCookie) },
                    enabled = !state.isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (state.isSubmitting) "校验中..." else "导入并登录")
                }
            }
        }

        state.message?.let { msg ->
            Spacer(Modifier.height(10.dp))
            Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ProfilePlaylistRow(
    playlist: com.cloudmusic.md3.core.model.PlaylistSummary,
    isOwner: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = com.cloudmusic.md3.core.designsystem.components.sizedNcmImageUrl(playlist.coverUrl, 180) ?: playlist.coverUrl,
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            com.cloudmusic.md3.core.designsystem.components.PlaylistPrivacyBadge(
                isPrivate = playlist.isPrivate,
                compact = true,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isOwner) "${playlist.trackCount} 首" else "${playlist.trackCount} 首 · ${playlist.creatorName}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!playlist.isLikedPlaylist) {
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = if (isOwner) "删除歌单" else "取消收藏",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
