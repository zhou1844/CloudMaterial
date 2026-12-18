package com.cloudmusic.md3.core.datastore.di

import com.cloudmusic.md3.core.datastore.AndroidEncryptedSessionStore
import com.cloudmusic.md3.core.ncm.NcmClient
import com.cloudmusic.md3.core.ncm.client.SessionStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SessionStoreBindModule {
    @Binds
    @Singleton
    abstract fun bindSessionStore(impl: AndroidEncryptedSessionStore): SessionStore
}

@Module
@InstallIn(SingletonComponent::class)
object NcmClientModule {
    @Provides
    @Singleton
    fun provideNcmClient(sessionStore: SessionStore): NcmClient = NcmClient(sessionStore)
}
