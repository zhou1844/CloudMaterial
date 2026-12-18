package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class RecommendAndDiscoverApi(private val client: NcmHttpClient) {

    /** Daily personalized recommended songs (requires login). */
    suspend fun fetchDailyRecommendSongs(): List<Track> {
        val root = client.postEapi("/api/v3/discovery/recommend/songs")
        val data = root.obj("data") ?: return emptyList()
        val songs = data.arr("dailySongs") ?: return emptyList()
        return songs.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parseTrack(o) } }
    }

    /** Personalized recommended playlists (requires login). */
    suspend fun fetchRecommendPlaylists(): List<PlaylistSummary> {
        val root = client.postEapi("/api/v1/discovery/recommend/resource")
        val arr = root.arr("recommend") ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parsePlaylistSummary(o) } }
    }

    /** Public personalized playlists (works logged out too). */
    suspend fun fetchPersonalizedPlaylists(limit: Int = 24): List<PlaylistSummary> {
        val root = client.postEapi(
            apiPath = "/api/personalized/playlist",
            params = mapOf("limit" to JsonPrimitive(limit))
        )
        val arr = root.arr("result") ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parsePlaylistSummary(o) } }
    }

    /** Public personalized new songs (works logged out too). */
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

    /** Official charts / toplists. */
    suspend fun fetchTopLists(): List<PlaylistSummary> {
        val root = client.postEapi("/api/toplist")
        val arr = root.arr("list") ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parsePlaylistSummary(o) } }
    }
}
