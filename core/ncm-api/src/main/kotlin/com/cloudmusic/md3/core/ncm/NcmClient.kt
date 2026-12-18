package com.cloudmusic.md3.core.ncm

import com.cloudmusic.md3.core.ncm.api.AccountApi
import com.cloudmusic.md3.core.ncm.api.AuthApi
import com.cloudmusic.md3.core.ncm.api.CommentApi
import com.cloudmusic.md3.core.ncm.api.RecommendAndDiscoverApi
import com.cloudmusic.md3.core.ncm.api.RoamApi
import com.cloudmusic.md3.core.ncm.api.SearchApi
import com.cloudmusic.md3.core.ncm.api.SongAndLyricApi
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import com.cloudmusic.md3.core.ncm.client.SessionStore
import okhttp3.OkHttpClient

/**
 * Unified facade for the independent NetEase Cloud Music direct protocol engine.
 * Each business domain is isolated in its own API class for clean maintenance and testing.
 */
class NcmClient(
    sessionStore: SessionStore,
    okHttpClient: OkHttpClient = NcmHttpClient.defaultOkHttpClient()
) {
    val httpClient = NcmHttpClient(sessionStore, okHttpClient)

    val auth = AuthApi(httpClient)
    val account = AccountApi(httpClient)
    val recommend = RecommendAndDiscoverApi(httpClient)
    val song = SongAndLyricApi(httpClient)
    val comment = CommentApi(httpClient)
    val search = SearchApi(httpClient)
    val roam = RoamApi(httpClient)

    val isLoggedIn: Boolean get() = httpClient.sessionStore.isLoggedIn
}
