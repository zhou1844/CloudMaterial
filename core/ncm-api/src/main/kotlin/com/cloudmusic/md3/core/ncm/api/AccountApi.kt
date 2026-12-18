package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.CloudDiskSummary
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.UserProfile
import com.cloudmusic.md3.core.model.VipInfo
import com.cloudmusic.md3.core.ncm.NcmException
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest

class AccountApi(private val client: NcmHttpClient) {
    private val log = CloudLogger.tagged("ncm-api:account")
    private val cloudUploadMutex = Mutex()

    /**
     * Fetches full account profile by combining `/api/nuser/account/get` and `/api/v1/user/detail/{uid}`.
     * Returns VIP status, level, follows, followers, total listened songs, avatar, and signature.
     */
    suspend fun fetchFullUserProfile(): UserProfile? {
        val accountRoot = client.postEapi("/api/nuser/account/get")
        val profileObj = accountRoot.obj("profile") ?: return null
        val userId = profileObj.long("userId") ?: return null

        val detailRoot = runCatching {
            client.postEapi("/api/v1/user/detail/$userId")
        }.getOrNull()

        val detailProfile = detailRoot?.obj("profile") ?: profileObj
        val vipType = detailProfile.int("vipType") ?: profileObj.int("vipType") ?: 0
        val redVipLevel = detailProfile.int("redVipLevel") ?: 0
        val isVip = vipType > 0 || redVipLevel > 0
        val badgeText = when {
            redVipLevel > 0 -> "黑胶 VIP · Lv.$redVipLevel"
            vipType == 11 -> "黑胶 VIP"
            vipType > 0 -> "VIP"
            else -> ""
        }

        val listenSongs = detailRoot?.int("listenSongs") ?: 0
        // Only use real duration if returned by server; never fabricate duration from listenSongs!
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

    /** Fetches any user's public profile by UID (for viewing other users' profiles). */
    suspend fun fetchUserProfileById(userId: Long): UserProfile? {
        val detailRoot = client.postEapi("/api/v1/user/detail/$userId")
        val p = detailRoot.obj("profile") ?: return null
        val vipType = p.int("vipType") ?: 0
        val redVipLevel = p.int("redVipLevel") ?: 0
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
                badgeText = if (redVipLevel > 0) "黑胶 VIP · Lv.$redVipLevel" else if (isVip) "黑胶 VIP" else ""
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

    /** Fetches artist info and hot tracks with fallback endpoints so no artist page is blank. */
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

    /** Fetches an artist's albums list (#7). */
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

    /** Fetches album metadata and full tracklist (#7). */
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

    /** Fetches all liked track IDs for the account. */
    suspend fun fetchLikedTrackIds(userId: Long): Set<Long> {
        val root = client.postEapi(
            apiPath = "/api/song/like/get",
            params = mapOf("uid" to JsonPrimitive(userId))
        )
        return root.arr("ids")?.mapNotNull { it.jsonPrimitive.longOrNull }?.toSet().orEmpty()
    }

    /** Account-level like or unlike a song. */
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

    /** Fetches user's NetEase Music Cloud Drive songs & quota. */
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
        val fastPassed: Boolean,
        val lyricUploaded: Boolean
    )

    /**
     * Compliant single-track upload to NetEase Cloud Drive (strictly serialized via Mutex).
     * Follows the official PC client protocol:
     * 1. `/api/cloud/upload/check` (MD5 fast-pass check)
     * 2. `/api/nos/token/alloc` (allocate NOS bucket, objectKey & token)
     * 3. Official LBS lookup + binary upload to NOS (`$host/$bucket/$encodedKey`)
     * 4. `/api/upload/cloud/info/v2` (register metadata)
     * 5. `/api/cloud/pub/v2` (publish to private cloud)
     * 6. Optional `/api/cloud/lyric/update` (bind `.lrc` lyrics when provided)
     */
    suspend fun uploadSingleCloudTrack(
        fileBytes: ByteArray,
        fileName: String,
        songTitle: String,
        artist: String = "未知歌手",
        album: String = "未知专辑",
        bitrateKbps: Int = 320,
        lyricText: String? = null,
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

            var lyricBound = false
            val trimmedLrc = lyricText?.trim()
            if (!trimmedLrc.isNullOrEmpty() && publishedId > 0L) {
                onStatus("正在绑定歌词至云盘歌曲...")
                lyricBound = runCatching {
                    client.postEapi(
                        apiPath = "/api/cloud/lyric/update",
                        params = mapOf(
                            "songId" to JsonPrimitive(publishedId),
                            "lrc" to JsonPrimitive(trimmedLrc)
                        )
                    )
                    true
                }.getOrElse { err ->
                    log.w("Cloud lyric bind skipped/failed for song=$publishedId: ${err.message}")
                    false
                }
            }

            log.i("Cloud single upload succeeded: song=$songTitle id=$publishedId fastPass=${!needUpload} lyricBound=$lyricBound")
            CloudUploadResult(
                songId = publishedId,
                fastPassed = !needUpload,
                lyricUploaded = lyricBound
            )
        }
    }
}
