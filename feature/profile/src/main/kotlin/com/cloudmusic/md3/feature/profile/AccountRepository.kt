package com.cloudmusic.md3.feature.profile

import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.database.dao.AccountDao
import com.cloudmusic.md3.core.database.entity.LikedTrackIdEntity
import com.cloudmusic.md3.core.database.entity.UserPlaylistEntity
import com.cloudmusic.md3.core.database.entity.UserProfileEntity
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.UserProfile
import com.cloudmusic.md3.core.ncm.NcmClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline-first Account Repository persisting user profile, VIP status, level, stats,
 * playlists, and account-level liked track IDs into Room.
 */
@Singleton
class AccountRepository @Inject constructor(
    private val ncmClient: NcmClient,
    private val accountDao: AccountDao,
    private val prefsRepo: UserPreferencesRepository,
    private val playerController: PlayerController
) {
    private val log = CloudLogger.tagged("feature:profile:repo")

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

    suspend fun syncAccountFromServer(): Result<UserProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val fetched = ncmClient.account.fetchFullUserProfile()
                ?: error("未获取到账号信息，请重新登录")
            accountDao.upsertProfile(UserProfileEntity.fromDomain(fetched))
            prefsRepo.setLastLoggedInUserId(fetched.userId)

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

    suspend fun logout() = withContext(Dispatchers.IO) {
        ncmClient.auth.logout()
        accountDao.clearProfiles()
        prefsRepo.setLastLoggedInUserId(null)
    }
}
