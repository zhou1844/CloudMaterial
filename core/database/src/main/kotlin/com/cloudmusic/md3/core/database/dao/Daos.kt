package com.cloudmusic.md3.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.cloudmusic.md3.core.database.entity.CustomEqPresetEntity
import com.cloudmusic.md3.core.database.entity.DownloadRecordEntity
import com.cloudmusic.md3.core.database.entity.LikedTrackIdEntity
import com.cloudmusic.md3.core.database.entity.SearchHistoryEntity
import com.cloudmusic.md3.core.database.entity.UserPlaylistEntity
import com.cloudmusic.md3.core.database.entity.UserProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM user_profiles ORDER BY updatedAtEpochMs DESC LIMIT 1")
    fun observeLatestProfile(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profiles WHERE userId = :userId LIMIT 1")
    suspend fun getProfile(userId: Long): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: UserProfileEntity)

    @Query("DELETE FROM user_profiles")
    suspend fun clearProfiles()

    @Query("SELECT * FROM user_playlists WHERE ownerUserId = :userId ORDER BY sortOrder ASC")
    fun observePlaylists(userId: Long): Flow<List<UserPlaylistEntity>>

    @Query("DELETE FROM user_playlists WHERE ownerUserId = :userId")
    suspend fun deletePlaylistsForUser(userId: Long)

    @Query("DELETE FROM user_playlists WHERE playlistId = :playlistId")
    suspend fun deletePlaylistById(playlistId: Long)

    @Query("UPDATE user_playlists SET privacy = :privacy WHERE playlistId = :playlistId")
    suspend fun updatePlaylistPrivacy(playlistId: Long, privacy: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylists(playlists: List<UserPlaylistEntity>)

    @Transaction
    suspend fun replacePlaylists(userId: Long, playlists: List<UserPlaylistEntity>) {
        deletePlaylistsForUser(userId)
        if (playlists.isNotEmpty()) insertPlaylists(playlists)
    }

    @Query("SELECT trackId FROM liked_track_ids WHERE userId = :userId")
    fun observeLikedTrackIds(userId: Long): Flow<List<Long>>

    @Query("DELETE FROM liked_track_ids WHERE userId = :userId")
    suspend fun clearLikedTrackIds(userId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLikedTrackIds(items: List<LikedTrackIdEntity>)

    @Query("DELETE FROM liked_track_ids WHERE userId = :userId AND trackId = :trackId")
    suspend fun removeLikedTrackId(userId: Long, trackId: Long)

    @Transaction
    suspend fun replaceLikedTrackIds(userId: Long, trackIds: Collection<Long>) {
        clearLikedTrackIds(userId)
        if (trackIds.isNotEmpty()) {
            insertLikedTrackIds(trackIds.map { LikedTrackIdEntity(userId, it) })
        }
    }
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY searchedAtMs DESC LIMIT 20")
    fun observeRecent(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE keyword = :keyword")
    suspend fun delete(keyword: String)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}

@Dao
interface EqPresetDao {
    @Query("SELECT * FROM custom_eq_presets ORDER BY createdAtMs DESC")
    fun observeCustomPresets(): Flow<List<CustomEqPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(preset: CustomEqPresetEntity)

    @Query("DELETE FROM custom_eq_presets WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM download_records ORDER BY downloadedAtMs DESC")
    fun observeDownloads(): Flow<List<DownloadRecordEntity>>

    @Query("SELECT * FROM download_records WHERE trackId = :trackId LIMIT 1")
    suspend fun getByTrackId(trackId: Long): DownloadRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: DownloadRecordEntity)

    @Query("DELETE FROM download_records WHERE trackId = :trackId")
    suspend fun delete(trackId: Long)
}
