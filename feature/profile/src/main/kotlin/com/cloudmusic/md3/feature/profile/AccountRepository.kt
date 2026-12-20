package com.cloudmusic.md3.feature.profile

import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.database.dao.AccountDao
import com.cloudmusic.md3.core.database.entity.LikedTrackIdEntity
import com.cloudmusic.md3.core.database.entity.UserPlaylistEntity
import com.cloudmusic.md3.core.database.entity.UserProfileEntity
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.SavedAccountSession
import com.cloudmusic.md3.core.model.UserProfile
import com.cloudmusic.md3.core.ncm.NcmClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** 离线优先账户仓库：支持多账号加密保存、一键切换与完整数据同步 */
@Singleton
class AccountRepository @Inject constructor(
    private val ncmClient: NcmClient,
    private val accountDao: AccountDao,
    private val prefsRepo: UserPreferencesRepository,
    private val playerController: PlayerController
) {
    private val log = CloudLogger.tagged("feature:profile:repo")
    private val json = Json { ignoreUnknownKeys = true }

    private val _savedAccounts = MutableStateFlow<List<SavedAccountSession>>(loadSavedAccountsFromStore())
    val savedAccounts: StateFlow<List<SavedAccountSession>> = _savedAccounts.asStateFlow()

    @Volatile
    private var backupCookiesForAddAccount: Map<String, String>? = null

    val profile: Flow<UserProfile?> = accountDao.observeLatestProfile().map { it?.toDomain() }

    @OptIn(ExperimentalCoroutinesApi::class)
    val playlists: Flow<List<PlaylistSummary>> = profile.flatMapLatest { user ->
        if (user == null) flowOf(emptyList())
        else accountDao.observePlaylists(user.userId).map { list -> list.map { it.toDomain() } }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val likedTrackIds: Flow<Set<Long>> = profile.flatMapLatest { user ->
        if (user == null) flowOf(emptySet())
        else accountDao.observeLikedTrackIds(user.userId).map { it.toSet() }
    }

    private fun loadSavedAccountsFromStore(): List<SavedAccountSession> {
        val raw = ncmClient.httpClient.sessionStore.getSavedAccountsJson().orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<SavedAccountSession>>(raw)
                .sortedByDescending { it.lastActiveMs }
        }.getOrDefault(emptyList())
    }

    private fun persistSavedAccounts(list: List<SavedAccountSession>) {
        val sorted = list.sortedByDescending { it.lastActiveMs }
        _savedAccounts.value = sorted
        runCatching {
            ncmClient.httpClient.sessionStore.putSavedAccountsJson(json.encodeToString(sorted))
        }
    }

    private fun upsertSavedAccount(user: UserProfile, cookies: Map<String, String>) {
        if (user.userId <= 0L || cookies["MUSIC_U"].isNullOrBlank()) return
        val session = SavedAccountSession(
            userId = user.userId,
            nickname = user.nickname,
            avatarUrl = user.avatarUrl,
            vipType = user.vip.vipType,
            redVipLevel = user.vip.redVipLevel,
            cookies = cookies,
            lastActiveMs = System.currentTimeMillis()
        )
        val next = _savedAccounts.value.filterNot { it.userId == user.userId } + session
        persistSavedAccounts(next)
    }

    /** 准备登录新账号：备份当前会话并临时清空 Cookie，避免干扰新账号登录 */
    fun prepareAddAccountSession() {
        val currentCookies = ncmClient.httpClient.sessionStore.getCookies()
        if (currentCookies.isNotEmpty() && !currentCookies["MUSIC_U"].isNullOrBlank()) {
            backupCookiesForAddAccount = currentCookies
            ncmClient.httpClient.sessionStore.clearCookies()
        }
    }

    /** 取消或失败添加新账号时无损恢复原账号会话 */
    fun restoreBackupSessionIfNeeded() {
        val backup = backupCookiesForAddAccount ?: return
        backupCookiesForAddAccount = null
        if (!ncmClient.isLoggedIn) {
            ncmClient.httpClient.sessionStore.replaceCookies(backup)
        }
    }

    suspend fun syncAccountFromServer(): Result<UserProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val fetched = ncmClient.account.fetchFullUserProfile()
                ?: error("未获取到账号信息，请重新登录")
            backupCookiesForAddAccount = null
            accountDao.clearProfiles()
            accountDao.upsertProfile(UserProfileEntity.fromDomain(fetched))
            prefsRepo.setLastLoggedInUserId(fetched.userId)
            upsertSavedAccount(fetched, ncmClient.httpClient.sessionStore.getCookies())

            coroutineScope {
                val plDeferred = async {
                    runCatching { ncmClient.account.fetchUserPlaylists(fetched.userId) }.getOrNull()
                }
                val likedDeferred = async {
                    runCatching { ncmClient.account.fetchLikedTrackIds(fetched.userId) }.getOrNull()
                }

                plDeferred.await()?.let { pls ->
                    val entities = pls.mapIndexed { idx, summary ->
                        UserPlaylistEntity.fromDomain(fetched.userId, summary, idx)
                    }
                    accountDao.replacePlaylists(fetched.userId, entities)
                }

                likedDeferred.await()?.let { likedIds ->
                    accountDao.replaceLikedTrackIds(fetched.userId, likedIds)
                }
            }
            log.i("Synced and persisted full account data for uid=${fetched.userId}")
            fetched
        }
    }

    /** 一键切换到已保存的其他账号 */
    suspend fun switchAccount(targetUserId: Long): Result<UserProfile> = withContext(Dispatchers.IO) {
        val target = _savedAccounts.value.firstOrNull { it.userId == targetUserId }
            ?: return@withContext Result.failure(IllegalStateException("未找到该账号会话"))
        val previousCookies = ncmClient.httpClient.sessionStore.getCookies()
        ncmClient.httpClient.sessionStore.replaceCookies(target.cookies)
        val result = syncAccountFromServer()
        if (result.isFailure && previousCookies.isNotEmpty()) {
            // 切换失败时回滚到原账号
            ncmClient.httpClient.sessionStore.replaceCookies(previousCookies)
        }
        result
    }

    /** 移除已保存账号（若为当前账号，自动切换到其余账号或退回未登录态） */
    suspend fun removeAccount(targetUserId: Long) = withContext(Dispatchers.IO) {
        val currentUid = profile.first()?.userId
        val remaining = _savedAccounts.value.filterNot { it.userId == targetUserId }
        persistSavedAccounts(remaining)

        if (currentUid == targetUserId) {
            val nextAccount = remaining.firstOrNull()
            if (nextAccount != null) {
                switchAccount(nextAccount.userId)
            } else {
                logout()
            }
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        val currentUid = profile.first()?.userId
        if (currentUid != null) {
            persistSavedAccounts(_savedAccounts.value.filterNot { it.userId == currentUid })
        }
        ncmClient.auth.logout()
        accountDao.clearProfiles()
        prefsRepo.setLastLoggedInUserId(null)
    }
}
