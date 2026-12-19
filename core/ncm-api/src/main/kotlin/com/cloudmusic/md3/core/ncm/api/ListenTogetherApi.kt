package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.ListenTogetherMember
import com.cloudmusic.md3.core.model.ListenTogetherPlayInfo
import com.cloudmusic.md3.core.model.ListenTogetherRoom
import com.cloudmusic.md3.core.ncm.NcmException
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

/** 房间状态查询结果（区分：仍在房间 / 已结束 / 网络错误） */
sealed class TogetherStatusResult {
    data class InRoom(val room: ListenTogetherRoom) : TogetherStatusResult()
    data object ClosedOrLeft : TogetherStatusResult()
    data object NetworkError : TogetherStatusResult()
}

/** 房间共享歌单与实时播控快照 */
data class TogetherSyncSnapshot(
    val displayListIds: List<Long> = emptyList(),
    val playlistVersion: Long = 0L,
    val playInfo: ListenTogetherPlayInfo? = null,
    val members: List<ListenTogetherMember> = emptyList()
)

/** 网易云官方「一起听」协议接口（全量使用真实 /api/listen/together 端点） */
class ListenTogetherApi(private val client: NcmHttpClient) {
    private val log = CloudLogger.tagged("ncm-api:together")

    /** 从任意含中文的分享文本中解析出 roomId 与 inviterId（支持短链重定向） */
    suspend fun resolveRoomFromShareText(rawInput: String): Pair<String, Long>? = withContext(Dispatchers.IO) {
        val text = rawInput.trim()
        if (text.isEmpty()) return@withContext null

        val urlMatch = Regex("""https?://[A-Za-z0-9\-._~:/?#\[\]@!$&'()*+,;=%]+""").find(text)?.value
        val candidateText = if (urlMatch != null && !urlMatch.contains("roomId=")) {
            runCatching {
                val req = Request.Builder().url(urlMatch).get().build()
                client.httpClient.newCall(req).execute().use { resp ->
                    resp.request.url.toString()
                }
            }.getOrDefault(urlMatch)
        } else {
            urlMatch ?: text
        }

        val decoded = runCatching { java.net.URLDecoder.decode(candidateText, "UTF-8") }.getOrDefault(candidateText)
        val decodedTwice = runCatching { java.net.URLDecoder.decode(decoded, "UTF-8") }.getOrDefault(decoded)
        val searchText = "$decodedTwice $candidateText"

        val roomId = Regex("""roomId=([A-Za-z0-9_-]+)""").find(searchText)?.groupValues?.get(1)
            ?: text.takeIf { it.matches(Regex("""[A-Za-z0-9_-]{8,80}""")) }
            ?: return@withContext null

        val inviterId = Regex("""(?:inviterId|userid|userId)=(\d+)""").find(searchText)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        log.i("Resolved share text -> roomId=$roomId inviterId=$inviterId")
        roomId to inviterId
    }

    /** 创建官方一起听房间 */
    suspend fun createRoom(trackId: Long, inviterId: Long): ListenTogetherRoom {
        val root = client.postEapi(
            apiPath = "/api/listen/together/room/create",
            params = mapOf(
                "refer" to JsonPrimitive("songplay_more"),
                "songId" to JsonPrimitive(trackId)
            )
        )
        val data = root.obj("data") ?: throw NcmException.DecodeError("创建一起听房间返回为空")
        val roomInfo = data.obj("roomInfo") ?: data
        val roomId = roomInfo.str("roomId") ?: data.str("roomId")
            ?: throw NcmException.DecodeError("未能获取到房间号")
        log.i("Created ListenTogether room=$roomId song=$trackId")
        return ListenTogetherRoom(
            roomId = roomId,
            inviterId = inviterId,
            songId = trackId,
            status = roomInfo.str("status") ?: "WAIT",
            members = parseMembers(roomInfo)
        )
    }

    /** 校验房间是否可加入 */
    suspend fun checkRoom(roomId: String): Boolean {
        val root = client.postEapi(
            apiPath = "/api/listen/together/room/check",
            params = mapOf("roomId" to JsonPrimitive(roomId)),
            checkBusinessCode = false
        )
        val code = root.int("code") ?: -1
        val joinable = root.obj("data")?.bool("joinable") ?: true
        log.d("checkRoom roomId=$roomId code=$code joinable=$joinable")
        return code == 200 && joinable
    }

    /** 正式接受邀请并加入好友的一起听房间 */
    suspend fun acceptRoom(roomId: String, inviterId: Long = 0L): Boolean {
        val params = buildMap<String, JsonElement> {
            put("roomId", JsonPrimitive(roomId))
            put("refer", JsonPrimitive("inbox_invite"))
            if (inviterId > 0L) put("inviterId", JsonPrimitive(inviterId))
        }
        val root = client.postEapi(
            apiPath = "/api/listen/together/play/invitation/accept",
            params = params,
            checkBusinessCode = false
        )
        val code = root.int("code") ?: -1
        val msg = root.str("message") ?: root.str("msg") ?: ""
        log.i("acceptRoom roomId=$roomId inviter=$inviterId code=$code msg=$msg")
        if (code != 200) {
            throw NcmException.BusinessError(code, msg.ifBlank { "加入一起听房间失败 (code=$code)" })
        }
        return true
    }

    /** 获取当前账号的一起听房间状态（精准区分对方退出 / 房间关闭 / 网络异常） */
    suspend fun fetchStatusResult(): TogetherStatusResult {
        return runCatching {
            val root = client.postEapi(
                apiPath = "/api/listen/together/status/get",
                checkBusinessCode = false
            )
            val data = root.obj("data") ?: return TogetherStatusResult.ClosedOrLeft
            val inRoom = data.bool("inRoom") ?: false
            val roomInfo = data.obj("roomInfo")
            val roomId = roomInfo?.str("roomId")?.takeIf { it.isNotBlank() }
            val status = roomInfo?.str("status") ?: ""
            if (!inRoom || roomId == null || status.equals("CLOSED", ignoreCase = true) || status.equals("END", ignoreCase = true)) {
                return TogetherStatusResult.ClosedOrLeft
            }
            val members = parseMembers(roomInfo)
            TogetherStatusResult.InRoom(
                ListenTogetherRoom(
                    roomId = roomId,
                    inviterId = roomInfo.long("creatorId") ?: 0L,
                    songId = roomInfo.long("songId") ?: 0L,
                    status = status.ifBlank { if (members.size >= 2) "CONNECTED" else "WAIT" },
                    members = members,
                    matchedDurationSec = roomInfo.long("matchedDuration") ?: 0L
                )
            )
        }.getOrElse {
            log.w("fetchStatusResult network error: ${it.message}")
            TogetherStatusResult.NetworkError
        }
    }

    /** 拉取一起听房间共享歌单 + 实时播控状态（双端同步核心接口） */
    suspend fun fetchSyncSnapshot(roomId: String): TogetherSyncSnapshot? {
        val root = client.postEapi(
            apiPath = "/api/listen/together/sync/playlist/get",
            params = mapOf("roomId" to JsonPrimitive(roomId)),
            checkBusinessCode = false
        )
        val data = root.obj("data") ?: return null
        val playlistObj = data.obj("playlist") ?: data

        // 网易云真实返回结构为 data.playlist.displayList.result（对象内嵌数组），同时兼容直出数组/字符串
        val displayIds = extractSongIds(playlistObj.obj("displayList")?.arr("result"))
            .ifEmpty { extractSongIds(data.obj("displayList")?.arr("result")) }
            .ifEmpty { extractSongIds(playlistObj.obj("randomList")?.arr("result")) }
            .ifEmpty { extractSongIds(playlistObj.arr("displayList")) }
            .ifEmpty { extractSongIds(data.arr("displayList")) }
            .ifEmpty { extractSongIds(playlistObj.arr("randomList")) }
            .ifEmpty { extractSongIdsFromString(playlistObj.str("displayList") ?: playlistObj.str("randomList")) }
            .ifEmpty { extractSongIdsFromObjects(data.arr("playlist")) }

        val versionArr = playlistObj.arr("version") ?: data.arr("version")
        val versionFromArr = versionArr
            ?.mapNotNull { (it as? JsonObject)?.long("version") }
            ?.maxOrNull()
        val version = versionFromArr
            ?: playlistObj.obj("version")?.long("version")
            ?: playlistObj.long("version")
            ?: data.long("version")
            ?: 0L

        val playInfo = parsePlayInfo(roomId, data, playlistObj)
        val members = parseMembers(data).ifEmpty { parseMembers(playlistObj) }
        log.d("syncSnapshot room=$roomId ids=${displayIds.size} ver=$version play=$playInfo keys=${data.keys}")
        return TogetherSyncSnapshot(
            displayListIds = displayIds,
            playlistVersion = version,
            playInfo = playInfo,
            members = members
        )
    }

    /** 上报心跳保活并解析服务端回传的实时播控状态（官方路径拼写为 heatbeat） */
    suspend fun sendHeartbeat(
        roomId: String,
        songId: Long,
        isPlaying: Boolean,
        progressMs: Long
    ): ListenTogetherPlayInfo? {
        val root = client.postEapi(
            apiPath = "/api/listen/together/heatbeat",
            params = mapOf(
                "roomId" to JsonPrimitive(roomId),
                "songId" to JsonPrimitive(songId),
                "playStatus" to JsonPrimitive(if (isPlaying) "PLAY" else "PAUSE"),
                "progress" to JsonPrimitive(progressMs)
            ),
            checkBusinessCode = false
        )
        val data = root.obj("data") ?: return null
        val playInfo = parsePlayInfo(roomId, data, null)
        log.d("heartbeat room=$roomId code=${root.int("code")} play=$playInfo keys=${data.keys}")
        return playInfo
    }

    /** 统一解析网易云一起听各接口返回的当前播放曲目、播放/暂停态与进度 */
    private fun parsePlayInfo(
        roomId: String,
        data: JsonObject,
        playlistObj: JsonObject?
    ): ListenTogetherPlayInfo? {
        val playStatusObj = data.obj("playStatus")
            ?: data.obj("playInfo")
            ?: data.obj("roomInfo")?.obj("playInfo")
            ?: playlistObj?.obj("playStatus")
        val playCmdObj = data.obj("playCommand")
            ?: data.obj("lastCommand")
            ?: data.obj("commandInfo")
        val currentTrackObj = data.obj("currentTrack")
            ?: playlistObj?.obj("currentTrack")

        val songId = playCmdObj?.long("targetSongId")
            ?: playCmdObj?.str("targetSongId")?.toLongOrNull()
            ?: playStatusObj?.long("songId")
            ?: playStatusObj?.str("songId")?.toLongOrNull()
            ?: playStatusObj?.long("targetSongId")
            ?: playStatusObj?.str("targetSongId")?.toLongOrNull()
            ?: currentTrackObj?.long("trackId")
            ?: currentTrackObj?.str("trackId")?.toLongOrNull()
            ?: currentTrackObj?.long("id")
            ?: data.long("songId")
            ?: data.str("songId")?.toLongOrNull()
            ?: data.obj("roomInfo")?.long("songId")
            ?: playlistObj?.long("anchorSongId")
            ?: playlistObj?.str("anchorSongId")?.toLongOrNull()
            ?: 0L

        val statusText = playCmdObj?.str("playStatus")
            ?: playStatusObj?.str("playStatus")
            ?: playStatusObj?.str("status")
            ?: data.str("playStatus")
            ?: data.str("status")
            ?: ""
        val hasStatus = statusText.equals("PLAY", ignoreCase = true) ||
            statusText.equals("PLAYING", ignoreCase = true) ||
            statusText.equals("PAUSE", ignoreCase = true) ||
            statusText.equals("PAUSED", ignoreCase = true)
        val isPlaying = when {
            statusText.equals("PLAY", ignoreCase = true) || statusText.equals("PLAYING", ignoreCase = true) -> true
            statusText.equals("PAUSE", ignoreCase = true) || statusText.equals("PAUSED", ignoreCase = true) -> false
            else -> playStatusObj?.bool("playing") ?: data.bool("playing") ?: true
        }

        val progressMs = playCmdObj?.long("progress")
            ?: playStatusObj?.long("progress")
            ?: playStatusObj?.long("currentProgress")
            ?: data.long("progress")
            ?: 0L

        val seq = playCmdObj?.long("clientSeq")
            ?: playStatusObj?.long("clientSeq")
            ?: data.long("clientSeq")
            ?: 0L

        if (songId <= 0L && !hasStatus) return null
        return ListenTogetherPlayInfo(
            roomId = roomId,
            songId = songId,
            isPlaying = isPlaying,
            progressMs = progressMs,
            clientSeq = seq
        )
    }

    /** 上报播放/暂停/切歌/拖拽进度指令给房间对方 */
    suspend fun reportPlayCommand(
        roomId: String,
        commandType: String,
        formerSongId: Long,
        targetSongId: Long,
        progressMs: Long,
        isPlaying: Boolean,
        clientSeq: Long
    ) {
        val cmdInfo = buildJsonObject {
            put("commandType", JsonPrimitive(commandType))
            put("progress", JsonPrimitive(progressMs))
            put("playStatus", JsonPrimitive(if (isPlaying) "PLAY" else "PAUSE"))
            put("formerSongId", JsonPrimitive(formerSongId.toString()))
            put("targetSongId", JsonPrimitive(targetSongId.toString()))
            put("clientSeq", JsonPrimitive(clientSeq))
        }
        val root = client.postEapi(
            apiPath = "/api/listen/together/play/command/report",
            params = mapOf(
                "roomId" to JsonPrimitive(roomId),
                "commandInfo" to JsonPrimitive(cmdInfo.toString())
            ),
            checkBusinessCode = false
        )
        log.d("reportPlayCommand type=$commandType song=$targetSongId play=$isPlaying code=${root.int("code")}")
    }

    /** 同步当前共享播放队列到一起听房间（携带真实 userId 与递增 version） */
    suspend fun syncPlaylist(
        roomId: String,
        userId: Long,
        trackIds: List<Long>,
        currentTrackId: Long,
        version: Long
    ) {
        if (trackIds.isEmpty()) return
        val idPrimitives = trackIds.distinct().take(100).map { JsonPrimitive(it.toString()) }
        val cmdInfo = buildJsonObject {
            put("commandType", JsonPrimitive("REPLACE"))
            put(
                "version",
                JsonArray(
                    listOf(
                        buildJsonObject {
                            put("userId", JsonPrimitive(userId))
                            put("version", JsonPrimitive(version))
                        }
                    )
                )
            )
            put("anchorSongId", JsonPrimitive(currentTrackId.toString()))
            put("anchorPosition", JsonPrimitive(-1))
            put("randomList", JsonArray(idPrimitives))
            put("displayList", JsonArray(idPrimitives))
        }
        val root = client.postEapi(
            apiPath = "/api/listen/together/sync/list/command/report",
            params = mapOf(
                "roomId" to JsonPrimitive(roomId),
                "playlistParam" to JsonPrimitive(cmdInfo.toString())
            ),
            checkBusinessCode = false
        )
        log.d("syncPlaylist room=$roomId count=${trackIds.size} ver=$version code=${root.int("code")}")
    }

    /** 结束/退出一起听房间 */
    suspend fun endRoom(roomId: String) {
        client.postEapi(
            apiPath = "/api/listen/together/end/v2",
            params = mapOf("roomId" to JsonPrimitive(roomId)),
            checkBusinessCode = false
        )
        log.i("Ended ListenTogether room=$roomId")
    }

    /** 拉取与指定曲目风格相近的相似推荐歌曲（用于一起听共同喜好推荐） */
    suspend fun fetchSimiSongs(songId: Long): List<com.cloudmusic.md3.core.model.Track> {
        val root = client.postEapi(
            apiPath = "/api/v1/discovery/simiSong",
            params = mapOf("songid" to JsonPrimitive(songId)),
            checkBusinessCode = false
        )
        return root.arr("songs")
            ?.mapNotNull { (it as? JsonObject)?.let { obj -> JsonParsers.parseTrack(obj) } }
            .orEmpty()
    }

    private fun extractSongIds(arr: JsonArray?): List<Long> =
        arr?.mapNotNull { runCatching { it.jsonPrimitive.content.toLongOrNull() }.getOrNull() }.orEmpty()

    private fun extractSongIdsFromString(raw: String?): List<Long> =
        raw?.split(",")?.mapNotNull { it.trim().toLongOrNull() }.orEmpty()

    private fun extractSongIdsFromObjects(arr: JsonArray?): List<Long> =
        arr?.mapNotNull { elem ->
            val o = elem as? JsonObject ?: return@mapNotNull null
            o.long("trackId") ?: o.str("trackId")?.toLongOrNull() ?: o.long("id")
        }.orEmpty()

    private fun parseMembers(roomObj: JsonObject): List<ListenTogetherMember> {
        val list = ArrayList<ListenTogetherMember>()
        val usersArr = roomObj.arr("roomUsers") ?: roomObj.arr("users")
        if (usersArr != null) {
            usersArr.forEach { elem ->
                val u = elem as? JsonObject ?: return@forEach
                val uid = u.long("userId") ?: u.long("id") ?: return@forEach
                list.add(
                    ListenTogetherMember(
                        userId = uid,
                        nickname = u.str("nickname") ?: "听友",
                        avatarUrl = normalizeHttps(u.str("avatarUrl") ?: u.str("avatar")).orEmpty()
                    )
                )
            }
        }
        listOfNotNull(roomObj.obj("creator"), roomObj.obj("matchUser"), roomObj.obj("inviter")).forEach { u ->
            val uid = u.long("userId") ?: u.long("id") ?: return@forEach
            if (list.none { it.userId == uid }) {
                list.add(
                    ListenTogetherMember(
                        userId = uid,
                        nickname = u.str("nickname") ?: "听友",
                        avatarUrl = normalizeHttps(u.str("avatarUrl") ?: u.str("avatar")).orEmpty()
                    )
                )
            }
        }
        return list
    }
}
