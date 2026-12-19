package com.cloudmusic.md3.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.cloudmusic.md3.core.database.dao.AccountDao
import com.cloudmusic.md3.core.database.dao.DownloadDao
import com.cloudmusic.md3.core.database.dao.EqPresetDao
import com.cloudmusic.md3.core.database.dao.SearchHistoryDao
import com.cloudmusic.md3.core.database.entity.CustomEqPresetEntity
import com.cloudmusic.md3.core.database.entity.DownloadRecordEntity
import com.cloudmusic.md3.core.database.entity.LikedTrackIdEntity
import com.cloudmusic.md3.core.database.entity.SearchHistoryEntity
import com.cloudmusic.md3.core.database.entity.UserPlaylistEntity
import com.cloudmusic.md3.core.database.entity.UserProfileEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        UserProfileEntity::class,
        UserPlaylistEntity::class,
        LikedTrackIdEntity::class,
        SearchHistoryEntity::class,
        CustomEqPresetEntity::class,
        DownloadRecordEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class CloudMusicDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun eqPresetDao(): EqPresetDao
    abstract fun downloadDao(): DownloadDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): CloudMusicDatabase =
        Room.databaseBuilder(
            context,
            CloudMusicDatabase::class.java,
            "cloudmusic_md3.db"
        ).fallbackToDestructiveMigration().build()

    @Provides
    fun provideAccountDao(db: CloudMusicDatabase): AccountDao = db.accountDao()

    @Provides
    fun provideSearchHistoryDao(db: CloudMusicDatabase): SearchHistoryDao = db.searchHistoryDao()

    @Provides
    fun provideEqPresetDao(db: CloudMusicDatabase): EqPresetDao = db.eqPresetDao()

    @Provides
    fun provideDownloadDao(db: CloudMusicDatabase): DownloadDao = db.downloadDao()
}
