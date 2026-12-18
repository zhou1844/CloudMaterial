package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.CommentAuthor
import com.cloudmusic.md3.core.model.CommentItem
import com.cloudmusic.md3.core.model.CommentPage
import com.cloudmusic.md3.core.model.CommentSortType
import com.cloudmusic.md3.core.model.HotSearchItem
import com.cloudmusic.md3.core.model.SearchResult
import com.cloudmusic.md3.core.model.SearchType
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class CommentApi(private val client: NcmHttpClient) {
    private val log = CloudLogger.tagged("ncm-api:comment")

    fun songThreadId(trackId: Long): String = "R_SO_4_$trackId"

    suspend fun fetchSongComments(
        trackId: Long,
        sortType: CommentSortType = CommentSortType.HOT,
        pageNo: Int = 1,
        pageSize: Int = 20,
        cursor: String? = null
    ): CommentPage {
        val safePage = pageNo.coerceAtLeast(1)
        val effectiveCursor = when {
            !cursor.isNullOrBlank() -> cursor
            sortType == CommentSortType.HOT -> "normalHot#${(safePage - 1) * pageSize}"
            else -> "-1"
        }
        val params = LinkedHashMap<String, JsonPrimitive>().apply {
            put("threadId", JsonPrimitive(songThreadId(trackId)))
            put("pageNo", JsonPrimitive(safePage))
            put("pageSize", JsonPrimitive(pageSize))
            put("sortType", JsonPrimitive(sortType.apiValue))
            put("cursor", JsonPrimitive(effectiveCursor))
            put("showInner", JsonPrimitive(true))
        }
        val root = client.postEapi("/api/v2/resource/comments", params)
        val data = root.obj("data") ?: return CommentPage(0, false, null, emptyList())
        val comments = data.arr("comments")?.mapNotNull { parseComment(it as? JsonObject) }.orEmpty()
        val returnedCursor = data.str("cursor")
        val hasMore = data.bool("hasMore") ?: (comments.size >= pageSize)
        return CommentPage(
            totalCount = data.int("totalCount") ?: comments.size,
            hasMore = hasMore,
            cursor = returnedCursor,
            comments = comments
        )
    }

    /** Fetches floor replies under a parent comment (#5). */
    suspend fun fetchCommentFloor(
        trackId: Long,
        parentCommentId: Long,
        time: Long = -1L,
        limit: Int = 20
    ): com.cloudmusic.md3.core.model.CommentFloorPage {
        val root = client.postEapi(
            apiPath = "/api/resource/comment/floor/get",
            params = mapOf(
                "parentCommentId" to JsonPrimitive(parentCommentId),
                "threadId" to JsonPrimitive(songThreadId(trackId)),
                "time" to JsonPrimitive(time),
                "limit" to JsonPrimitive(limit)
            )
        )
        val data = root.obj("data") ?: return com.cloudmusic.md3.core.model.CommentFloorPage(0, false)
        val owner = parseComment(data.obj("ownerComment"))
        val replies = data.arr("comments")?.mapNotNull { parseComment(it as? JsonObject) }.orEmpty()
        return com.cloudmusic.md3.core.model.CommentFloorPage(
            totalCount = data.int("totalCount") ?: replies.size,
            hasMore = data.bool("hasMore") ?: false,
            nextTime = data.long("time") ?: -1L,
            ownerComment = owner,
            replies = replies
        )
    }

    /** Posts a new top-level comment on a song (in-app commenting). */
    suspend fun postSongComment(trackId: Long, content: String): CommentItem? {
        val root = client.postEapi(
            apiPath = "/api/resource/comments/add",
            params = mapOf(
                "threadId" to JsonPrimitive(songThreadId(trackId)),
                "content" to JsonPrimitive(content)
            )
        )
        log.i("Posted comment to trackId=$trackId (length=${content.length})")
        return parseComment(root.obj("comment"))
    }

    /** Replies to an existing comment on a song. */
    suspend fun replySongComment(trackId: Long, targetCommentId: Long, content: String): CommentItem? {
        val root = client.postEapi(
            apiPath = "/api/v1/resource/comments/reply",
            params = mapOf(
                "threadId" to JsonPrimitive(songThreadId(trackId)),
                "commentId" to JsonPrimitive(targetCommentId),
                "content" to JsonPrimitive(content)
            )
        )
        log.i("Replied to commentId=$targetCommentId on trackId=$trackId")
        return parseComment(root.obj("comment"))
    }

    /** Likes or unlikes a comment. */
    suspend fun setCommentLiked(trackId: Long, commentId: Long, like: Boolean) {
        val path = if (like) "/api/v1/comment/like" else "/api/v1/comment/unlike"
        client.postEapi(
            apiPath = path,
            params = mapOf(
                "threadId" to JsonPrimitive(songThreadId(trackId)),
                "commentId" to JsonPrimitive(commentId)
            )
        )
    }

    private fun parseComment(obj: JsonObject?): CommentItem? {
        if (obj == null) return null
        val commentId = obj.long("commentId") ?: return null
        val userObj = obj.obj("user")
        val author = CommentAuthor(
            userId = userObj?.long("userId") ?: 0L,
            nickname = userObj?.str("nickname") ?: "网易云用户",
            avatarUrl = normalizeHttps(userObj?.str("avatarUrl")).orEmpty(),
            isVip = (userObj?.int("vipType") ?: 0) > 0
        )
        val beReplied = obj.arr("beReplied")?.firstOrNull() as? JsonObject
        val repliedUser = beReplied?.obj("user")?.let { u ->
            CommentAuthor(
                userId = u.long("userId") ?: 0L,
                nickname = u.str("nickname") ?: "",
                avatarUrl = normalizeHttps(u.str("avatarUrl")).orEmpty(),
                isVip = (u.int("vipType") ?: 0) > 0
            )
        }
        return CommentItem(
            commentId = commentId,
            author = author,
            content = obj.str("content").orEmpty(),
            timeMs = obj.long("time") ?: 0L,
            timeDisplay = obj.str("timeStr").orEmpty(),
            likedCount = obj.int("likedCount") ?: 0,
            liked = obj.bool("liked") ?: false,
            replyCount = obj.obj("showFloorComment")?.int("replyCount") ?: 0,
            ipLocation = obj.obj("ipLocation")?.str("location")?.takeIf { it.isNotBlank() },
            repliedTo = repliedUser,
            repliedContent = beReplied?.str("content")
        )
    }
}

class SearchApi(private val client: NcmHttpClient) {

    suspend fun search(
        keywords: String,
        type: SearchType = SearchType.SONGS,
        limit: Int = 30,
        offset: Int = 0
    ): SearchResult {
        val root = client.postEapi(
            apiPath = "/api/cloudsearch/pc",
            params = mapOf(
                "s" to JsonPrimitive(keywords),
                "type" to JsonPrimitive(type.apiCode),
                "limit" to JsonPrimitive(limit),
                "offset" to JsonPrimitive(offset),
                "total" to JsonPrimitive(true)
            )
        )
        val res = root.obj("result") ?: return SearchResult()
        return when (type) {
            SearchType.SONGS -> {
                val tracks = res.arr("songs")?.mapNotNull { (it as? JsonObject)?.let(JsonParsers::parseTrack) }.orEmpty()
                val total = res.int("songCount") ?: tracks.size
                SearchResult(tracks = tracks, totalCount = total, hasMore = offset + tracks.size < total)
            }
            SearchType.PLAYLISTS -> {
                val pls = res.arr("playlists")?.mapNotNull { (it as? JsonObject)?.let(JsonParsers::parsePlaylistSummary) }.orEmpty()
                val total = res.int("playlistCount") ?: pls.size
                SearchResult(playlists = pls, totalCount = total, hasMore = offset + pls.size < total)
            }
            SearchType.ARTISTS -> {
                val artists = res.arr("artists")?.mapNotNull { (it as? JsonObject)?.let(JsonParsers::parseArtist) }.orEmpty()
                val total = res.int("artistCount") ?: artists.size
                SearchResult(artists = artists, totalCount = total, hasMore = offset + artists.size < total)
            }
            SearchType.ALBUMS -> {
                val albums = res.arr("albums")?.mapNotNull { (it as? JsonObject)?.let(JsonParsers::parseAlbum) }.orEmpty()
                val total = res.int("albumCount") ?: albums.size
                SearchResult(albums = albums, totalCount = total, hasMore = offset + albums.size < total)
            }
            SearchType.USERS -> {
                val users = res.arr("userprofiles")?.mapNotNull { elem ->
                    val o = elem as? JsonObject ?: return@mapNotNull null
                    val uid = o.long("userId") ?: return@mapNotNull null
                    com.cloudmusic.md3.core.model.UserSummary(
                        userId = uid,
                        nickname = o.str("nickname") ?: "网易云用户",
                        avatarUrl = normalizeHttps(o.str("avatarUrl")).orEmpty(),
                        signature = o.str("signature").orEmpty(),
                        isVip = (o.int("vipType") ?: 0) > 0
                    )
                }.orEmpty()
                val total = res.int("userprofileCount") ?: users.size
                SearchResult(users = users, totalCount = total, hasMore = offset + users.size < total)
            }
        }
    }

    suspend fun fetchHotSearches(): List<HotSearchItem> {
        val detailed = runCatching {
            val root = client.postEapi("/api/search/hot/detail")
            root.arr("data")?.mapNotNull { elem ->
                val o = elem as? JsonObject ?: return@mapNotNull null
                val word = o.str("searchWord") ?: return@mapNotNull null
                HotSearchItem(
                    keyword = word,
                    score = o.int("score") ?: 0,
                    content = o.str("content").orEmpty(),
                    iconType = o.int("iconType") ?: 0
                )
            }.orEmpty()
        }.getOrDefault(emptyList())

        if (detailed.isNotEmpty()) return detailed

        return runCatching {
            val root = client.postEapi(
                apiPath = "/api/search/hot",
                params = mapOf("type" to JsonPrimitive(1111))
            )
            root.obj("result")?.arr("hots")?.mapNotNull { elem ->
                val o = elem as? JsonObject ?: return@mapNotNull null
                val word = o.str("first") ?: return@mapNotNull null
                HotSearchItem(keyword = word, score = o.int("second") ?: 0)
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    suspend fun fetchDefaultKeyword(): String? {
        return runCatching {
            val root = client.postEapi("/api/search/defaultkeyword/get")
            root.obj("data")?.str("showKeyword")
                ?: root.obj("data")?.str("realkeyword")
        }.getOrNull()
    }

    suspend fun fetchSuggestions(keyword: String): List<String> {
        if (keyword.isBlank()) return emptyList()
        val root = client.postEapi(
            apiPath = "/api/search/suggest/keyword",
            params = mapOf("s" to JsonPrimitive(keyword))
        )
        return root.obj("result")?.arr("allMatch")?.mapNotNull {
            (it as? JsonObject)?.str("keyword")
        }.orEmpty()
    }
}

class RoamApi(private val client: NcmHttpClient) {

    /** Fetches next batch of Personal FM (私人漫游) tracks. */
    suspend fun fetchPersonalFm(): List<Track> {
        val root = client.postEapi("/api/v1/radio/get")
        return root.arr("data")?.mapNotNull { (it as? JsonObject)?.let(JsonParsers::parseTrack) }.orEmpty()
    }

    /** Moves a song to FM trash (不喜欢). */
    suspend fun trashFmTrack(trackId: Long) {
        client.postEapi(
            apiPath = "/api/radio/trash/add",
            params = mapOf(
                "alg" to JsonPrimitive("RT"),
                "songId" to JsonPrimitive(trackId),
                "time" to JsonPrimitive(25)
            )
        )
    }

    /** Heartbeat / Intelligence mode based on a liked track & playlist. */
    suspend fun fetchHeartbeatTracks(trackId: Long, playlistId: Long): List<Track> {
        val root = client.postEapi(
            apiPath = "/api/playmode/intelligence/list",
            params = mapOf(
                "songId" to JsonPrimitive(trackId),
                "playlistId" to JsonPrimitive(playlistId),
                "type" to JsonPrimitive("fromPlayOne"),
                "count" to JsonPrimitive(1)
            )
        )
        return root.arr("data")?.mapNotNull { elem ->
            val o = elem as? JsonObject ?: return@mapNotNull null
            o.obj("songInfo")?.let(JsonParsers::parseTrack)
        }.orEmpty()
    }
}
