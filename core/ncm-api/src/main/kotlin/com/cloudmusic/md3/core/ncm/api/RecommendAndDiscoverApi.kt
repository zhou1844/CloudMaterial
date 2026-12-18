package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class RecommendAndDiscoverApi(private val client: NcmHttpClient) {

    /** 每日推荐单曲（需登录） */
    suspend fun fetchDailyRecommendSongs(): List<Track> {
        val root = client.postEapi("/api/v3/discovery/recommend/songs")
        val data = root.obj("data") ?: return emptyList()
        val songs = data.arr("dailySongs") ?: return emptyList()
        return songs.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parseTrack(o) } }
    }

    /** 专属推荐歌单（需登录） */
    suspend fun fetchRecommendPlaylists(): List<PlaylistSummary> {
        val root = client.postEapi("/api/v1/discovery/recommend/resource")
        val arr = root.arr("recommend") ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parsePlaylistSummary(o) } }
    }

    /** 公共推荐歌单 */
    suspend fun fetchPersonalizedPlaylists(limit: Int = 24): List<PlaylistSummary> {
        val root = client.postEapi(
            apiPath = "/api/personalized/playlist",
            params = mapOf("limit" to JsonPrimitive(limit))
        )
        val arr = root.arr("result") ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parsePlaylistSummary(o) } }
    }

    /** 推荐新歌速递 */
    suspend fun fetchPersonalizedNewSongs(limit: Int = 12): List<Track> {
        val root = client.postEapi(
            apiPath = "/api/personalized/newsong",
            params = mapOf(
                "type" to JsonPrimitive("recommend"),
                "limit" to JsonPrimitive(limit)
            )
        )
        val arr = root.arr("result") ?: return emptyList()
        return arr.mapNotNull { elem ->
            val o = elem as? JsonObject ?: return@mapNotNull null
            val songObj = o.obj("song") ?: o
            JsonParsers.parseTrack(songObj)
        }
    }

    /** Category playlists for Discover (精选) tab. */
    suspend fun fetchCategoryPlaylists(
        category: String = "全部",
        order: String = "hot",
        limit: Int = 30,
        offset: Int = 0
    ): List<PlaylistSummary> {
        val root = client.postEapi(
            apiPath = "/api/playlist/list",
            params = mapOf(
                "cat" to JsonPrimitive(category),
                "order" to JsonPrimitive(order),
                "limit" to JsonPrimitive(limit),
                "offset" to JsonPrimitive(offset),
                "total" to JsonPrimitive(true)
            )
        )
        val arr = root.arr("playlists") ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parsePlaylistSummary(o) } }
    }

    /** 官方排行榜列表 */
    suspend fun fetchTopLists(): List<PlaylistSummary> {
        val root = client.postEapi("/api/toplist")
        val arr = root.arr("list") ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parsePlaylistSummary(o) } }
    }
}
