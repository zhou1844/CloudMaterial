package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.CloudDiskSummary
import com.cloudmusic.md3.core.model.MessageUnreadCount
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.PrivateChatMessage
import com.cloudmusic.md3.core.model.PrivateConversation
import com.cloudmusic.md3.core.model.ReceivedCommentMessage
import com.cloudmusic.md3.core.model.ReceivedNoticeMessage
import com.cloudmusic.md3.core.model.UserProfile
import com.cloudmusic.md3.core.model.VipInfo
import com.cloudmusic.md3.core.ncm.NcmException
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest

class AccountApi(private val client: NcmHttpClient) {
    private val log = CloudLogger.tagged("ncm-api:account")
    private val cloudUploadMutex = Mutex()

    /** 拉取完整账户资料（VIP、等级、关注、粉丝、听歌数与头像） */
    suspend fun fetchFullUserProfile(): UserProfile? {
        val accountRoot = client.postEapi("/api/nuser/account/get")
        val profileObj = accountRoot.obj("profile") ?: return null
        val userId = profileObj.long("userId") ?: return null

        val detailRoot = runCatching {
            client.postEapi("/api/v1/user/detail/$userId")
        }.getOrNull()

        val detailProfile = detailRoot?.obj("profile") ?: profileObj
        val vipType = detailProfile.int("vipType") ?: profileObj.int("vipType") ?: 0
        var redVipLevel = detailProfile.obj("vipRights")?.int("redVipLevel")
            ?: detailRoot?.obj("vipRights")?.int("redVipLevel")
            ?: detailProfile.int("redVipLevel")
            ?: profileObj.int("redVipLevel")
            ?: 0
        if (redVipLevel <= 0 && vipType > 0) {
            // 兜底查询黑胶会员详情接口获取准确等级
            val vipInfoRoot = runCatching {
                client.postEapi("/api/music-vip-membership/client/vip/info", checkBusinessCode = false)
            }.getOrNull()
            redVipLevel = vipInfoRoot?.obj("data")?.int("redVipLevel")
                ?: vipInfoRoot?.obj("data")?.obj("associator")?.int("vipLevel")
                ?: 0
        }
        val isVip = vipType > 0 || redVipLevel > 0
        val badgeText = when {
            redVipLevel > 0 -> "黑胶VIP · Lv.$redVipLevel"
            isVip -> "黑胶VIP"
            else -> ""
        }

        val listenSongs = detailRoot?.int("listenSongs") ?: 0
        // 仅使用服务端真实听歌时长，不虚构估算
        val realListenSeconds = detailRoot?.long("listenTime")
            ?: detailProfile.long("listenTime")
            ?: 0L

        val profile = UserProfile(
            userId = userId,
            nickname = detailProfile.str("nickname") ?: profileObj.str("nickname") ?: "网易云用户",
            avatarUrl = normalizeHttps(detailProfile.str("avatarUrl") ?: profileObj.str("avatarUrl")).orEmpty(),
            backgroundUrl = normalizeHttps(detailProfile.str("backgroundUrl") ?: profileObj.str("backgroundUrl")),
            signature = detailProfile.str("signature") ?: profileObj.str("signature") ?: "",
            vip = VipInfo(
                isVip = isVip,
                vipType = vipType,
                redVipLevel = redVipLevel,
                badgeText = badgeText
            ),
            level = detailRoot?.int("level") ?: 0,
            follows = detailProfile.int("follows") ?: 0,
            followeds = detailProfile.int("followeds") ?: 0,
            listenSongs = listenSongs,
            totalListenSeconds = realListenSeconds,
            createDays = detailRoot?.int("createDays") ?: 0,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        log.i("Fetched profile uid=$userId vip=$isVip level=${profile.level} listenSongs=$listenSongs")
        return profile
    }

    /** 按 UID 拉取用户公开主页资料 */
    suspend fun fetchUserProfileById(userId: Long): UserProfile? {
        val detailRoot = client.postEapi("/api/v1/user/detail/$userId")
        val p = detailRoot.obj("profile") ?: return null
        val vipType = p.int("vipType") ?: 0
        val redVipLevel = p.obj("vipRights")?.int("redVipLevel")
            ?: detailRoot.obj("vipRights")?.int("redVipLevel")
            ?: p.int("redVipLevel")
            ?: 0
        val isVip = vipType > 0 || redVipLevel > 0
        val listenSongs = detailRoot.int("listenSongs") ?: 0
        return UserProfile(
            userId = userId,
            nickname = p.str("nickname") ?: "网易云用户",
            avatarUrl = normalizeHttps(p.str("avatarUrl")).orEmpty(),
            backgroundUrl = normalizeHttps(p.str("backgroundUrl")),
            signature = p.str("signature").orEmpty(),
            vip = VipInfo(
                isVip = isVip,
                vipType = vipType,
                redVipLevel = redVipLevel,
                badgeText = if (redVipLevel > 0) "黑胶VIP · Lv.$redVipLevel" else if (isVip) "黑胶VIP" else ""
            ),
            level = detailRoot.int("level") ?: 0,
            follows = p.int("follows") ?: 0,
            followeds = p.int("followeds") ?: 0,
            listenSongs = listenSongs,
            totalListenSeconds = detailRoot.long("listenTime") ?: 0L,
            createDays = detailRoot.int("createDays") ?: 0,
            updatedAtEpochMs = System.currentTimeMillis()
        )
    }

    /** 拉取指定用户的关注列表 */
    suspend fun fetchUserFollows(userId: Long, limit: Int = 80, offset: Int = 0): List<UserProfile> {
        val root = client.postEapi(
            apiPath = "/api/user/getfollows/$userId",
            params = mapOf(
                "limit" to JsonPrimitive(limit),
                "offset" to JsonPrimitive(offset),
                "order" to JsonPrimitive(true)
            )
        )
        return root.arr("follow")?.mapNotNull { elem ->
            parseSimpleUser(elem as? JsonObject ?: return@mapNotNull null)
        }.orEmpty()
    }

    /** 拉取指定用户的粉丝列表 */
    suspend fun fetchUserFolloweds(userId: Long, limit: Int = 80, offset: Int = 0): List<UserProfile> {
        val root = client.postEapi(
            apiPath = "/api/user/getfolloweds/$userId",
            params = mapOf(
                "userId" to JsonPrimitive(userId),
                "limit" to JsonPrimitive(limit),
                "offset" to JsonPrimitive(offset),
                "time" to JsonPrimitive(-1)
            )
        )
        return root.arr("followeds")?.mapNotNull { elem ->
            parseSimpleUser(elem as? JsonObject ?: return@mapNotNull null)
        }.orEmpty()
    }

    private fun parseSimpleUser(u: JsonObject): UserProfile? {
        val uid = u.long("userId") ?: return null
        val vipType = u.int("vipType") ?: 0
        val redVipLevel = u.obj("vipRights")?.int("redVipLevel")
            ?: u.int("redVipLevel")
            ?: 0
        val isVip = vipType > 0 || redVipLevel > 0
        return UserProfile(
            userId = uid,
            nickname = u.str("nickname").orEmpty().ifBlank { "网易云用户" },
            avatarUrl = normalizeHttps(u.str("avatarUrl")).orEmpty(),
            signature = u.str("signature").orEmpty(),
            vip = VipInfo(
                isVip = isVip,
                vipType = vipType,
                redVipLevel = redVipLevel,
                badgeText = if (redVipLevel > 0) "黑胶VIP · Lv.$redVipLevel" else if (isVip) "黑胶VIP" else ""
            ),
            follows = u.int("follows") ?: 0,
            followeds = u.int("followeds") ?: 0
        )
    }

    /** 拉取账号最近听歌历史记录（优先 /api/record/recent/song，兜底 /api/v1/play/record） */
    suspend fun fetchRecentPlayHistory(userId: Long, limit: Int = 100): List<com.cloudmusic.md3.core.model.Track> {
        val recentRoot = runCatching {
            client.postEapi(
                apiPath = "/api/record/recent/song",
                params = mapOf("limit" to JsonPrimitive(limit)),
                checkBusinessCode = false
            )
        }.getOrNull()
        val recentTracks = recentRoot?.obj("data")?.arr("list")?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val songObj = obj.obj("data") ?: obj.obj("song") ?: obj
            JsonParsers.parseTrack(songObj)
        }.orEmpty()
        if (recentTracks.isNotEmpty()) return recentTracks

        val recordRoot = runCatching {
            client.postEapi(
                apiPath = "/api/v1/play/record",
                params = mapOf(
                    "uid" to JsonPrimitive(userId),
                    "type" to JsonPrimitive(1)
                ),
                checkBusinessCode = false
            )
        }.getOrNull()
        val weekList = recordRoot?.arr("weekData") ?: recordRoot?.arr("allData")
        return weekList?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val songObj = obj.obj("song") ?: obj
            JsonParsers.parseTrack(songObj)
        }.orEmpty()
    }

    /** 拉取歌手详情与热门单曲（含多端点兜底） */
    suspend fun fetchArtistDetail(artistId: Long): com.cloudmusic.md3.core.model.ArtistDetail {
        val primaryRoot = runCatching { client.postEapi("/api/v1/artist/$artistId") }.getOrNull()
        val artistObj = primaryRoot?.obj("artist")
        var hotSongs = primaryRoot?.arr("hotSongs")
            ?.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parseTrack(o) } }
            .orEmpty()

        var name = artistObj?.str("name")
        var avatarUrl = normalizeHttps(artistObj?.str("picUrl") ?: artistObj?.str("img1v1Url"))
        var briefDesc = artistObj?.str("briefDesc").orEmpty()
        var musicSize = artistObj?.int("musicSize") ?: hotSongs.size
        var albumSize = artistObj?.int("albumSize") ?: 0

        if (name.isNullOrBlank()) {
            val headRoot = runCatching {
                client.postEapi("/api/artist/head/info/get", mapOf("id" to JsonPrimitive(artistId)))
            }.getOrNull()
            val headArtist = headRoot?.obj("data")?.obj("artist")
            if (headArtist != null) {
                name = headArtist.str("name")
                avatarUrl = normalizeHttps(headArtist.str("avatar") ?: headArtist.str("cover"))
                briefDesc = headArtist.str("briefDesc").orEmpty()
                musicSize = headArtist.int("musicSize") ?: musicSize
                albumSize = headArtist.int("albumSize") ?: albumSize
            }
        }

        if (hotSongs.isEmpty()) {
            val songsRoot = runCatching {
                client.postEapi(
                    apiPath = "/api/v1/artist/songs",
                    params = mapOf(
                        "id" to JsonPrimitive(artistId),
                        "order" to JsonPrimitive("hot"),
                        "limit" to JsonPrimitive(50),
                        "offset" to JsonPrimitive(0),
                        "private_cloud" to JsonPrimitive(true),
                        "work_type" to JsonPrimitive(1)
                    )
                )
            }.getOrNull()
            hotSongs = songsRoot?.arr("songs")
                ?.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parseTrack(o) } }
                .orEmpty()
        }

        return com.cloudmusic.md3.core.model.ArtistDetail(
            id = artistId,
            name = name ?: hotSongs.firstOrNull()?.artists?.firstOrNull { it.id == artistId }?.name ?: "歌手",
            avatarUrl = avatarUrl ?: hotSongs.firstOrNull()?.coverUrl.orEmpty(),
            briefDesc = briefDesc,
            musicCount = musicSize.coerceAtLeast(hotSongs.size),
            albumCount = albumSize,
            hotTracks = hotSongs
        )
    }

    /** 拉取歌手专辑列表 */
    suspend fun fetchArtistAlbums(artistId: Long, limit: Int = 50, offset: Int = 0): List<com.cloudmusic.md3.core.model.AlbumRef> {
        val root = client.postEapi(
            apiPath = "/api/artist/albums/$artistId",
            params = mapOf(
                "limit" to JsonPrimitive(limit),
                "offset" to JsonPrimitive(offset),
                "total" to JsonPrimitive(true)
            )
        )
        return root.arr("hotAlbums")?.mapNotNull { elem ->
            (elem as? JsonObject)?.let(JsonParsers::parseAlbum)
        }.orEmpty()
    }

    /** 拉取专辑详情与曲目列表 */
    suspend fun fetchAlbumDetail(albumId: Long): com.cloudmusic.md3.core.model.AlbumDetail {
        val root = client.postEapi("/api/v1/album/$albumId")
        val albumObj = root.obj("album")
        val songs = root.arr("songs")
            ?.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parseTrack(o) } }
            .orEmpty()
        return com.cloudmusic.md3.core.model.AlbumDetail(
            id = albumId,
            name = albumObj?.str("name") ?: "专辑",
            coverUrl = normalizeHttps(albumObj?.str("picUrl")).orEmpty(),
            artistName = albumObj?.obj("artist")?.str("name")
                ?: songs.firstOrNull()?.artistText.orEmpty(),
            publishTimeMs = albumObj?.long("publishTime") ?: 0L,
            description = albumObj?.str("description").orEmpty(),
            tracks = songs
        )
    }

    /** Fetches user's created and subscribed playlists (including "我喜欢的音乐"). */
    suspend fun fetchUserPlaylists(userId: Long, limit: Int = 200, offset: Int = 0): List<PlaylistSummary> {
        val root = client.postEapi(
            apiPath = "/api/user/playlist",
            params = mapOf(
                "uid" to JsonPrimitive(userId),
                "limit" to JsonPrimitive(limit),
                "offset" to JsonPrimitive(offset),
                "includeVideo" to JsonPrimitive(true)
            )
        )
        val arr = root.arr("playlist") ?: return emptyList()
        return arr.mapNotNull { elem ->
            (elem as? JsonObject)?.let { JsonParsers.parsePlaylistSummary(it, ownerUid = userId) }
        }
    }

    /** 创建新歌单（支持公开/隐私与可选上传裁剪后的自定义歌单封面） */
    suspend fun createPlaylist(
        name: String,
        isPrivate: Boolean = false,
        coverJpegBytes: ByteArray? = null
    ): PlaylistSummary {
        val root = client.postEapi(
            apiPath = "/api/playlist/create",
            params = mapOf(
                "name" to JsonPrimitive(name),
                "privacy" to JsonPrimitive(if (isPrivate) "10" else "0"),
                "type" to JsonPrimitive("NORMAL")
            )
        )
        val plObj = root.obj("playlist")
        val playlistId = plObj?.long("id") ?: root.long("id")
            ?: throw NcmException.DecodeError("创建歌单失败：未返回歌单 ID")
        var coverUrl = normalizeHttps(plObj?.str("coverImgUrl")).orEmpty()
        if (coverJpegBytes != null && coverJpegBytes.isNotEmpty()) {
            val uploaded = runCatching { updatePlaylistCover(playlistId, coverJpegBytes) }.getOrNull()
            if (!uploaded.isNullOrBlank()) coverUrl = uploaded
        }
        return PlaylistSummary(
            id = playlistId,
            name = plObj?.str("name") ?: name,
            coverUrl = coverUrl,
            trackCount = plObj?.int("trackCount") ?: 0,
            creatorName = plObj?.obj("creator")?.str("nickname").orEmpty(),
            creatorId = plObj?.long("userId") ?: plObj?.obj("creator")?.long("userId") ?: 0L,
            isSubscribed = false,
            isLikedPlaylist = false,
            privacy = plObj?.int("privacy") ?: if (isPrivate) 10 else 0
        )
    }

    /** 设置已有自建歌单的公开或隐私状态（privacy: 0=公开, 10=隐私） */
    suspend fun updatePlaylistPrivacy(playlistId: Long, isPrivate: Boolean) {
        client.postEapi(
            apiPath = "/api/playlist/update/privacy",
            params = mapOf(
                "id" to JsonPrimitive(playlistId),
                "privacy" to JsonPrimitive(if (isPrivate) 10 else 0)
            )
        )
    }

    /** 删除用户自建歌单 */
    suspend fun deletePlaylist(playlistId: Long) {
        client.postEapi(
            apiPath = "/api/playlist/remove",
            params = mapOf("ids" to JsonPrimitive("[$playlistId]"))
        )
        log.i("Deleted playlist pid=$playlistId")
    }

    /** 收藏或取消收藏他人歌单 */
    suspend fun subscribePlaylist(playlistId: Long, subscribe: Boolean) {
        val path = if (subscribe) "/api/playlist/subscribe" else "/api/playlist/unsubscribe"
        client.postEapi(
            apiPath = path,
            params = mapOf("id" to JsonPrimitive(playlistId))
        )
        log.i("Playlist subscribe updated: pid=$playlistId subscribe=$subscribe")
    }

    /** 取消收藏他人歌单 */
    suspend fun unsubscribePlaylist(playlistId: Long) = subscribePlaylist(playlistId, subscribe = false)

    /** 拉取账户喜欢歌曲 ID 集合 */
    suspend fun fetchLikedTrackIds(userId: Long): Set<Long> {
        val root = client.postEapi(
            apiPath = "/api/song/like/get",
            params = mapOf("uid" to JsonPrimitive(userId))
        )
        return root.arr("ids")?.mapNotNull { it.jsonPrimitive.longOrNull }?.toSet().orEmpty()
    }

    /** 账户级喜欢/取消喜欢歌曲 */
    suspend fun setTrackLiked(trackId: Long, like: Boolean) {
        client.postEapi(
            apiPath = "/api/song/like",
            params = mapOf(
                "trackId" to JsonPrimitive(trackId),
                "like" to JsonPrimitive(like),
                "time" to JsonPrimitive(3),
                "alg" to JsonPrimitive("itembased")
            )
        )
        log.i("Account like updated: trackId=$trackId like=$like")
    }

    /** 添加指定歌曲到用户自建歌单 */
    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) =
        addTracksToPlaylist(playlistId, listOf(trackId))

    /** 批量添加歌曲到用户自建歌单 */
    suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        val idsJson = trackIds.joinToString(prefix = "[", postfix = "]")
        client.postEapi(
            apiPath = "/api/playlist/manipulate/tracks",
            params = mapOf(
                "op" to JsonPrimitive("add"),
                "pid" to JsonPrimitive(playlistId),
                "trackIds" to JsonPrimitive(idsJson),
                "imme" to JsonPrimitive("true")
            )
        )
        log.i("Tracks added to playlist: pid=$playlistId count=${trackIds.size}")
    }

    /** 将指定歌曲从用户自建歌单移除 */
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) =
        removeTracksFromPlaylist(playlistId, listOf(trackId))

    /** 批量将歌曲从用户自建歌单移除 */
    suspend fun removeTracksFromPlaylist(playlistId: Long, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        val idsJson = trackIds.joinToString(prefix = "[", postfix = "]")
        client.postEapi(
            apiPath = "/api/playlist/manipulate/tracks",
            params = mapOf(
                "op" to JsonPrimitive("del"),
                "pid" to JsonPrimitive(playlistId),
                "trackIds" to JsonPrimitive(idsJson),
                "imme" to JsonPrimitive("true")
            )
        )
        log.i("Tracks removed from playlist: pid=$playlistId count=${trackIds.size}")
    }

    /** 账户级更换自建歌单封面（申请 NOS 图片令牌 -> 直传图片 -> 绑定歌单封面） */
    suspend fun updatePlaylistCover(playlistId: Long, jpegBytes: ByteArray): String = withContext(Dispatchers.IO) {
        if (jpegBytes.isEmpty()) throw NcmException.BusinessError(-1, "图片数据为空")
        val fileName = "cover_${System.currentTimeMillis()}.jpg"
        val tokenRoot = client.postEapi(
            apiPath = "/api/nos/token/alloc",
            params = mapOf(
                "bucket" to JsonPrimitive("yyimgs"),
                "ext" to JsonPrimitive("jpg"),
                "filename" to JsonPrimitive(fileName),
                "local" to JsonPrimitive(false),
                "nos_product" to JsonPrimitive(0),
                "type" to JsonPrimitive("other")
            )
        )
        val result = tokenRoot.obj("result") ?: throw NcmException.DecodeError("无法获取封面上传令牌")
        val docId = result.str("docId") ?: result.long("docId")?.toString()
            ?: throw NcmException.DecodeError("缺少封面 docId")
        val objectKey = result.str("objectKey") ?: throw NcmException.DecodeError("缺少封面 objectKey")
        val nosToken = result.str("token") ?: throw NcmException.DecodeError("缺少封面 NOS token")

        val encodedKey = objectKey.trimStart('/').replace("/", "%2F")
        val uploadUrl = "https://nosup-hz1.127.net/yyimgs/$encodedKey?offset=0&complete=true&version=1.0"
        val req = Request.Builder()
            .url(uploadUrl)
            .post(jpegBytes.toRequestBody("image/jpeg".toMediaType()))
            .header("x-nos-token", nosToken)
            .header("Content-Type", "image/jpeg")
            .build()
        client.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val err = resp.body?.string()?.take(200).orEmpty()
                throw NcmException.HttpError(resp.code, "封面图片上传失败: $err")
            }
        }

        val updateRoot = client.postEapi(
            apiPath = "/api/playlist/cover/update",
            params = mapOf(
                "id" to JsonPrimitive(playlistId),
                "coverImgId" to JsonPrimitive(docId)
            )
        )
        val newUrl = normalizeHttps(updateRoot.obj("data")?.str("url")).orEmpty()
        log.i("Updated playlist cover pid=$playlistId docId=$docId")
        newUrl
    }

    /** 账户级更换用户头像（申请 NOS 图片令牌 -> 直传图片 -> 绑定头像） */
    suspend fun updateUserAvatar(jpegBytes: ByteArray): String = withContext(Dispatchers.IO) {
        if (jpegBytes.isEmpty()) throw NcmException.BusinessError(-1, "头像图片数据为空")
        val fileName = "avatar_${System.currentTimeMillis()}.jpg"
        val tokenRoot = client.postEapi(
            apiPath = "/api/nos/token/alloc",
            params = mapOf(
                "bucket" to JsonPrimitive("yyimgs"),
                "ext" to JsonPrimitive("jpg"),
                "filename" to JsonPrimitive(fileName),
                "local" to JsonPrimitive(false),
                "nos_product" to JsonPrimitive(0),
                "type" to JsonPrimitive("other")
            )
        )
        val result = tokenRoot.obj("result") ?: throw NcmException.DecodeError("无法获取头像上传令牌")
        val docId = result.str("docId") ?: result.long("docId")?.toString()
            ?: throw NcmException.DecodeError("缺少头像 docId")
        val objectKey = result.str("objectKey") ?: throw NcmException.DecodeError("缺少头像 objectKey")
        val nosToken = result.str("token") ?: throw NcmException.DecodeError("缺少头像 NOS token")

        val encodedKey = objectKey.trimStart('/').replace("/", "%2F")
        val uploadUrl = "https://nosup-hz1.127.net/yyimgs/$encodedKey?offset=0&complete=true&version=1.0"
        val req = Request.Builder()
            .url(uploadUrl)
            .post(jpegBytes.toRequestBody("image/jpeg".toMediaType()))
            .header("x-nos-token", nosToken)
            .header("Content-Type", "image/jpeg")
            .build()
        client.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val err = resp.body?.string()?.take(200).orEmpty()
                throw NcmException.HttpError(resp.code, "头像图片上传失败: $err")
            }
        }

        val updateRoot = client.postEapi(
            apiPath = "/api/user/avatar/upload/v1",
            params = mapOf("imgid" to JsonPrimitive(docId))
        )
        val newUrl = normalizeHttps(updateRoot.obj("data")?.str("url")).orEmpty()
        log.i("Updated user avatar docId=$docId")
        newUrl
    }

    /** 删除音乐网盘内指定歌曲 */
    suspend fun deleteCloudTrack(trackId: Long) = deleteCloudTracks(listOf(trackId))

    /** 批量删除音乐网盘内歌曲 */
    suspend fun deleteCloudTracks(trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        val idsJson = trackIds.joinToString(prefix = "[", postfix = "]")
        client.postEapi(
            apiPath = "/api/cloud/del",
            params = mapOf("songIds" to JsonPrimitive(idsJson))
        )
        log.i("Deleted cloud tracks count=${trackIds.size}")
    }

    /** 拉取音乐网盘曲库与容量信息 */
    suspend fun fetchCloudDisk(limit: Int = 200, offset: Int = 0): CloudDiskSummary {
        val root = client.postEapi(
            apiPath = "/api/v1/cloud/get",
            params = mapOf(
                "limit" to JsonPrimitive(limit),
                "offset" to JsonPrimitive(offset)
            )
        )
        val total = root.int("count") ?: 0
        val used = root.str("size")?.toLongOrNull() ?: root.long("size") ?: 0L
        val max = root.str("maxSize")?.toLongOrNull() ?: root.long("maxSize") ?: 0L
        val tracks = root.arr("data")?.mapNotNull { elem ->
            val item = elem as? JsonObject ?: return@mapNotNull null
            val simpleSong = item.obj("simpleSong")
            if (simpleSong != null) {
                JsonParsers.parseTrack(simpleSong, isCloud = true)
            } else {
                null
            }
        }.orEmpty()
        return CloudDiskSummary(
            totalCount = total,
            usedBytes = used,
            maxBytes = max,
            tracks = tracks
        )
    }

    data class CloudUploadResult(
        val songId: Long,
        val fastPassed: Boolean
    )

    /** 合规单曲网盘上传（互斥锁串行，仅上传音频） */
    suspend fun uploadSingleCloudTrack(
        fileBytes: ByteArray,
        fileName: String,
        songTitle: String,
        artist: String = "未知歌手",
        album: String = "未知专辑",
        bitrateKbps: Int = 320,
        onStatus: (String) -> Unit = {}
    ): CloudUploadResult = cloudUploadMutex.withLock {
        withContext(Dispatchers.IO) {
            if (fileBytes.isEmpty()) throw NcmException.BusinessError(-1, "音频文件为空")
            if (fileBytes.size > 180 * 1024 * 1024) {
                throw NcmException.BusinessError(-1, "单曲文件不能超过 180 MB")
            }

            val ext = fileName.substringAfterLast('.', "mp3").lowercase().ifBlank { "mp3" }
            val allowedExt = setOf("mp3", "flac", "m4a", "wav", "aac", "ogg")
            if (ext !in allowedExt) {
                throw NcmException.BusinessError(-1, "仅支持 mp3 / flac / m4a / wav / aac / ogg 音频格式")
            }

            val md5 = MessageDigest.getInstance("MD5")
                .digest(fileBytes)
                .joinToString("") { "%02x".format(it) }
            val bitrate = (bitrateKbps.coerceIn(64, 1411) * 1000).toString()
            val cleanBaseName = fileName.substringBeforeLast('.').ifBlank { songTitle }

            onStatus("正在校验音频 MD5...")
            val checkRoot = client.postEapi(
                apiPath = "/api/cloud/upload/check",
                params = mapOf(
                    "bitrate" to JsonPrimitive(bitrate),
                    "ext" to JsonPrimitive(""),
                    "length" to JsonPrimitive(fileBytes.size),
                    "md5" to JsonPrimitive(md5),
                    "songId" to JsonPrimitive("0"),
                    "version" to JsonPrimitive(1)
                )
            )
            val needUpload = checkRoot.bool("needUpload") ?: true
            val checkedSongId = checkRoot.str("songId") ?: checkRoot.long("songId")?.toString() ?: "0"

            onStatus("正在申请官方上传令牌...")
            val tokenRoot = client.postEapi(
                apiPath = "/api/nos/token/alloc",
                params = mapOf(
                    "bucket" to JsonPrimitive(""),
                    "ext" to JsonPrimitive(ext),
                    "filename" to JsonPrimitive(cleanBaseName),
                    "local" to JsonPrimitive(false),
                    "nos_product" to JsonPrimitive(3),
                    "type" to JsonPrimitive("audio"),
                    "md5" to JsonPrimitive(md5)
                )
            )
            val tokenResult = tokenRoot.obj("result")
                ?: throw NcmException.DecodeError("无法获取网盘上传令牌")
            val bucket = tokenResult.str("bucket")?.takeIf { it.isNotBlank() }
                ?: "jd-musicrep-privatecloud-audio-public"
            val objectKey = tokenResult.str("objectKey")
                ?: throw NcmException.DecodeError("缺少 objectKey")
            val nosToken = tokenResult.str("token")
                ?: throw NcmException.DecodeError("缺少 NOS token")
            val resourceId = tokenResult.str("resourceId")
                ?: tokenResult.long("resourceId")?.toString()
                ?: throw NcmException.DecodeError("缺少 resourceId")

            if (needUpload) {
                onStatus("正在分配最佳传输节点...")
                val uploadHost = runCatching {
                    val lbsReq = Request.Builder()
                        .url("https://wanproxy.127.net/lbs?version=1.0&bucketname=$bucket")
                        .get()
                        .build()
                    client.httpClient.newCall(lbsReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            val obj = client.json.parseToJsonElement(body) as? JsonObject
                            obj?.arr("upload")?.firstOrNull()?.jsonPrimitive?.content
                        } else null
                    }
                }.getOrNull()?.trimEnd('/') ?: "https://ymusic.nos-hz.163yun.com"

                onStatus("正在上传音频 (${"%.1f".format(fileBytes.size / (1024f * 1024f))} MB)...")
                val encodedObjectKey = objectKey.trimStart('/').replace("/", "%2F")
                val uploadUrl = "$uploadHost/$bucket/$encodedObjectKey?offset=0&complete=true&version=1.0"
                val mimeType = when (ext) {
                    "flac" -> "audio/flac"
                    "wav" -> "audio/wav"
                    "m4a", "aac" -> "audio/mp4"
                    "ogg" -> "audio/ogg"
                    else -> "audio/mpeg"
                }
                val uploadReq = Request.Builder()
                    .url(uploadUrl)
                    .post(fileBytes.toRequestBody(mimeType.toMediaType()))
                    .header("x-nos-token", nosToken)
                    .header("Content-MD5", md5)
                    .header("Content-Type", mimeType)
                    .build()
                client.httpClient.newCall(uploadReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string()?.take(200).orEmpty()
                        throw NcmException.HttpError(resp.code, "网盘传输失败: $err")
                    }
                }
            } else {
                onStatus("触发云端匹配秒传...")
            }

            onStatus("正在写入歌曲信息...")
            val infoRoot = client.postEapi(
                apiPath = "/api/upload/cloud/info/v2",
                params = mapOf(
                    "md5" to JsonPrimitive(md5),
                    "songid" to JsonPrimitive(checkedSongId),
                    "filename" to JsonPrimitive(fileName),
                    "song" to JsonPrimitive(songTitle.ifBlank { cleanBaseName }),
                    "album" to JsonPrimitive(album.ifBlank { "未知专辑" }),
                    "artist" to JsonPrimitive(artist.ifBlank { "未知歌手" }),
                    "bitrate" to JsonPrimitive(bitrate),
                    "resourceId" to JsonPrimitive(resourceId)
                )
            )
            val finalSongId = infoRoot.str("songId")
                ?: infoRoot.long("songId")?.toString()
                ?: checkedSongId

            onStatus("正在发布到私人网盘...")
            val pubRoot = client.postEapi(
                apiPath = "/api/cloud/pub/v2",
                params = mapOf("songid" to JsonPrimitive(finalSongId))
            )
            val publishedId = pubRoot.obj("privateCloud")?.long("songId")
                ?: finalSongId.toLongOrNull()
                ?: 0L

            log.i("Cloud single upload succeeded: song=$songTitle id=$publishedId fastPass=${!needUpload}")
            CloudUploadResult(
                songId = publishedId,
                fastPassed = !needUpload
            )
        }
    }

    // ==================== 私信与站内消息 ====================

    private val msgJson = Json { ignoreUnknownKeys = true }

    /** 拉取站内未读消息数（私信 / 评论 / 通知） */
    suspend fun fetchUnreadMessageCount(): MessageUnreadCount {
        val root = runCatching {
            client.postEapi("/api/pl/count", checkBusinessCode = false)
        }.getOrNull() ?: return MessageUnreadCount()
        return MessageUnreadCount(
            privateMsgCount = root.int("msg") ?: 0,
            commentCount = root.int("comment") ?: 0,
            noticeCount = root.int("notice") ?: 0
        )
    }

    /** 拉取私信会话列表 */
    suspend fun fetchPrivateConversations(
        limit: Int = 30,
        offset: Int = 0
    ): List<PrivateConversation> {
        val root = client.postEapi(
            apiPath = "/api/msg/private/users",
            params = mapOf(
                "offset" to JsonPrimitive(offset),
                "limit" to JsonPrimitive(limit),
                "total" to JsonPrimitive("true")
            )
        )
        val arr = root.arr("msgs") ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val fromUser = obj.obj("fromUser") ?: return@mapNotNull null
            val uid = fromUser.long("userId") ?: return@mapNotNull null
            val vipRights = fromUser.obj("vipRights")
            val vipLevel = vipRights?.int("redVipLevel") ?: fromUser.int("redVipLevel") ?: 0
            val isVip = (fromUser.int("vipType") ?: 0) > 0 || vipLevel > 0
            val lastMsgRaw = obj.str("lastMsg").orEmpty()
            val preview = extractPrivateMsgText(lastMsgRaw)
            PrivateConversation(
                userId = uid,
                nickname = fromUser.str("nickname") ?: "云村用户",
                avatarUrl = normalizeHttps(fromUser.str("avatarUrl")).orEmpty(),
                lastMsgText = preview,
                lastMsgTimeMs = obj.long("lastMsgTime") ?: 0L,
                newMsgCount = obj.int("newMsgCount") ?: 0,
                isVip = isVip,
                vipLevel = vipLevel
            )
        }
    }

    /** 拉取与指定用户的私信聊天记录（按时间升序返回） */
    suspend fun fetchPrivateChatHistory(
        peerUserId: Long,
        myUserId: Long,
        limit: Int = 30,
        before: Long = 0L
    ): List<PrivateChatMessage> {
        val root = client.postEapi(
            apiPath = "/api/msg/private/history",
            params = mapOf(
                "userId" to JsonPrimitive(peerUserId),
                "limit" to JsonPrimitive(limit),
                "time" to JsonPrimitive(before),
                "total" to JsonPrimitive("true")
            )
        )
        val arr = root.arr("msgs") ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val fromUser = obj.obj("fromUser")
            val fromUid = fromUser?.long("userId") ?: 0L
            val msgText = extractPrivateMsgText(obj.str("msg").orEmpty())
            PrivateChatMessage(
                id = obj.long("id") ?: obj.long("time") ?: 0L,
                fromUserId = fromUid,
                fromNickname = fromUser?.str("nickname") ?: "云村用户",
                fromAvatarUrl = normalizeHttps(fromUser?.str("avatarUrl")).orEmpty(),
                text = msgText,
                timeMs = obj.long("time") ?: 0L,
                isFromMe = myUserId > 0L && fromUid == myUserId
            )
        }.sortedBy { it.timeMs }
    }

    /** 发送文字私信 */
    suspend fun sendPrivateTextMessage(toUserId: Long, text: String) {
        client.postEapi(
            apiPath = "/api/msg/private/send",
            params = mapOf(
                "type" to JsonPrimitive("text"),
                "msg" to JsonPrimitive(text),
                "userIds" to JsonPrimitive("[$toUserId]")
            )
        )
    }

    /** 拉取收到的评论与回复消息 */
    suspend fun fetchReceivedComments(
        myUserId: Long,
        limit: Int = 30,
        beforeTime: Long = -1L
    ): List<ReceivedCommentMessage> {
        val root = client.postEapi(
            apiPath = "/api/v1/user/comments/$myUserId",
            params = mapOf(
                "beforeTime" to JsonPrimitive(beforeTime.toString()),
                "limit" to JsonPrimitive(limit),
                "total" to JsonPrimitive("true"),
                "uid" to JsonPrimitive(myUserId)
            )
        )
        val arr = root.arr("comments") ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val user = obj.obj("user")
            val uid = user?.long("userId") ?: 0L
            val vipRights = user?.obj("vipRights")
            val vipLevel = vipRights?.int("redVipLevel") ?: user?.int("redVipLevel") ?: 0
            val isVip = (user?.int("vipType") ?: 0) > 0 || vipLevel > 0
            val resourceJsonStr = obj.str("resourceJson")
            val resourceName = obj.str("resourceName").orEmpty().ifBlank {
                parseResourceNameFromJson(resourceJsonStr)
            }
            val songId = extractSongIdFromCommentMessage(obj, resourceJsonStr)
            val commentId = obj.long("commetId") ?: obj.long("commentId") ?: 0L
            val parentId = obj.long("parentCommentId")?.takeIf { it > 0L }
                ?: obj.long("beRepliedCommentId")?.takeIf { it > 0L }
                ?: 0L
            ReceivedCommentMessage(
                id = commentId.takeIf { it > 0L } ?: obj.long("time") ?: 0L,
                userId = uid,
                nickname = user?.str("nickname") ?: "云村乐迷",
                avatarUrl = normalizeHttps(user?.str("avatarUrl")).orEmpty(),
                content = obj.str("content").orEmpty(),
                beRepliedContent = obj.str("beRepliedContent").orEmpty(),
                resourceName = resourceName,
                songId = songId,
                targetCommentId = commentId,
                parentCommentId = parentId,
                timeMs = obj.long("time") ?: 0L,
                isVip = isVip,
                vipLevel = vipLevel
            )
        }
    }

    /** 拉取收到的点赞与站内通知消息 */
    suspend fun fetchReceivedNotices(
        limit: Int = 30,
        lastTime: Long = -1L
    ): List<ReceivedNoticeMessage> {
        val root = client.postEapi(
            apiPath = "/api/msg/notices",
            params = mapOf(
                "limit" to JsonPrimitive(limit),
                "time" to JsonPrimitive(lastTime)
            )
        )
        val arr = root.arr("notices") ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val rawNotice = obj.str("notice").orEmpty()
            val noticeObj = runCatching { msgJson.parseToJsonElement(rawNotice).jsonObject }.getOrNull()
            val user = noticeObj?.obj("user")
            val uid = user?.long("userId") ?: 0L
            val nickname = user?.str("nickname") ?: "系统通知"
            val avatarUrl = normalizeHttps(user?.str("avatarUrl")).orEmpty()
            val type = noticeObj?.int("type") ?: 0
            val commentObj = noticeObj?.obj("comment")
            val playlistObj = noticeObj?.obj("playlist")
            val generalObj = noticeObj?.obj("generalNotice")

            val (actionText, detailText, isLike) = when (type) {
                1 -> Triple("赞了你的动态", noticeObj?.obj("track")?.str("info") ?: "", true)
                2 -> Triple("收藏了你的歌单", playlistObj?.str("name").orEmpty(), false)
                6 -> Triple("赞了你的评论", commentObj?.str("content").orEmpty(), true)
                10 -> Triple(
                    generalObj?.str("actionDesc")?.ifBlank { "站内通知" } ?: "站内通知",
                    generalObj?.str("content").orEmpty(),
                    generalObj?.str("actionDesc")?.contains("赞") == true
                )
                else -> Triple(
                    generalObj?.str("actionDesc")?.ifBlank { "收到新通知" } ?: "收到新通知",
                    commentObj?.str("content") ?: playlistObj?.str("name") ?: generalObj?.str("content").orEmpty(),
                    false
                )
            }
            val noticeSongId = extractSongIdFromThreadId(commentObj?.str("threadId"))
                .takeIf { it > 0L }
                ?: extractSongIdFromThreadId(noticeObj?.str("threadId"))
                .takeIf { it > 0L }
                ?: noticeObj?.obj("track")?.long("id")
                ?: 0L
            val noticeSongName = commentObj?.str("resourceName").orEmpty().ifBlank {
                noticeObj?.obj("track")?.str("name").orEmpty()
            }
            val noticeCommentId = commentObj?.long("commentId") ?: 0L
            val noticeParentId = commentObj?.long("parentCommentId")?.takeIf { it > 0L }
                ?: commentObj?.long("beRepliedCommentId")?.takeIf { it > 0L }
                ?: 0L
            ReceivedNoticeMessage(
                id = obj.long("id") ?: obj.long("time") ?: 0L,
                userId = uid,
                nickname = nickname,
                avatarUrl = avatarUrl,
                actionText = actionText,
                detailText = detailText,
                songId = noticeSongId,
                songName = noticeSongName,
                targetCommentId = noticeCommentId,
                parentCommentId = noticeParentId,
                timeMs = obj.long("time") ?: 0L,
                isLikeNotice = isLike
            )
        }
    }

    private fun extractSongIdFromThreadId(threadId: String?): Long {
        if (threadId.isNullOrBlank()) return 0L
        val match = Regex("R_SO_4_(\\d+)").find(threadId) ?: return 0L
        return match.groupValues.getOrNull(1)?.toLongOrNull() ?: 0L
    }

    private fun extractSongIdFromCommentMessage(obj: JsonObject, resourceJsonStr: String?): Long {
        val fromThread = extractSongIdFromThreadId(obj.str("threadId"))
        if (fromThread > 0L) return fromThread
        val resType = obj.int("resourceType") ?: -1
        if (!resourceJsonStr.isNullOrBlank()) {
            val resObj = runCatching { msgJson.parseToJsonElement(resourceJsonStr).jsonObject }.getOrNull()
            if (resObj != null) {
                val nestedSongId = resObj.obj("song")?.long("id") ?: 0L
                if (nestedSongId > 0L) return nestedSongId
                if (resType == 4 || resType == -1) {
                    val directId = resObj.long("id") ?: 0L
                    if (directId > 0L) return directId
                }
            }
        }
        return if (resType == 4) obj.long("resourceId") ?: 0L else 0L
    }

    private fun extractPrivateMsgText(raw: String): String {
        if (raw.isBlank()) return ""
        val parsed = runCatching { msgJson.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return raw
        val msg = parsed.str("msg").orEmpty()
        val title = parsed.str("title").orEmpty()
        val songName = parsed.obj("song")?.str("name")
        val playlistName = parsed.obj("playlist")?.str("name")
        val albumName = parsed.obj("album")?.str("name")
        return when {
            msg.isNotBlank() -> msg
            !songName.isNullOrBlank() -> "[分享单曲] $songName"
            !playlistName.isNullOrBlank() -> "[分享歌单] $playlistName"
            !albumName.isNullOrBlank() -> "[分享专辑] $albumName"
            title.isNotBlank() -> title
            else -> "[消息]"
        }
    }

    private fun parseResourceNameFromJson(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val obj = runCatching { msgJson.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return ""
        return obj.str("name").orEmpty()
    }
}
