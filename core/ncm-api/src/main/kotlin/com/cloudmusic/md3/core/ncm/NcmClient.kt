package com.cloudmusic.md3.core.ncm

import com.cloudmusic.md3.core.ncm.api.AccountApi
import com.cloudmusic.md3.core.ncm.api.AuthApi
import com.cloudmusic.md3.core.ncm.api.CommentApi
import com.cloudmusic.md3.core.ncm.api.ListenTogetherApi
import com.cloudmusic.md3.core.ncm.api.RecommendAndDiscoverApi
import com.cloudmusic.md3.core.ncm.api.RoamApi
import com.cloudmusic.md3.core.ncm.api.SearchApi
import com.cloudmusic.md3.core.ncm.api.SongAndLyricApi
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import com.cloudmusic.md3.core.ncm.client.SessionStore
import okhttp3.OkHttpClient

/** 网易云直连协议统一门面，按业务域拆分子 API */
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
    val listenTogether = ListenTogetherApi(httpClient)

    val isLoggedIn: Boolean get() = httpClient.sessionStore.isLoggedIn
}
