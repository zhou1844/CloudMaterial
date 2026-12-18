package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.ListenTogetherMember
import com.cloudmusic.md3.core.model.ListenTogetherPlayInfo
import com.cloudmusic.md3.core.model.ListenTogetherRoom
import com.cloudmusic.md3.core.ncm.NcmException
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 网易云官方「一起听」协议接口（与官方 App 房间互通） */
class ListenTogetherApi(private val client: NcmHttpClient) {
    private val log = CloudLogger.tagged("ncm-api:together")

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

    /** 校验并尝试加入已有一起听房间 */
    suspend fun checkRoom(roomId: String): Boolean {
        val root = client.postEapi(
            apiPath = "/api/listen/together/room/check",
            params = mapOf("roomId" to JsonPrimitive(roomId)),
            checkBusinessCode = false
        )
        val data = root.obj("data")
        return (root.int("code") == 200) && (data?.bool("joinable") != false)
    }

    /** 获取当前账号的一起听房间状态与双人成员信息 */
    suspend fun fetchStatus(): ListenTogetherRoom? {
        val root = client.postEapi(
            apiPath = "/api/listen/together/status/get",
            checkBusinessCode = false
        )
        val data = root.obj("data") ?: return null
        val inRoom = data.bool("inRoom") ?: false
        val roomInfo = data.obj("roomInfo") ?: return null
        val roomId = roomInfo.str("roomId")?.takeIf { it.isNotBlank() } ?: return null
        if (!inRoom && roomInfo.str("status") == "CLOSED") return null
        return ListenTogetherRoom(
            roomId = roomId,
            inviterId = roomInfo.long("creatorId") ?: 0L,
            songId = roomInfo.long("songId") ?: 0L,
            status = roomInfo.str("status") ?: "CONNECTED",
            members = parseMembers(roomInfo),
            matchedDurationSec = roomInfo.long("matchedDuration") ?: 0L
        )
    }

    /** 拉取指定房间的实时播放进度与状态 */
    suspend fun fetchPlayInfo(roomId: String): ListenTogetherPlayInfo? {
        val root = client.postEapi(
            apiPath = "/api/listen/together/play/info/get",
            params = mapOf("roomId" to JsonPrimitive(roomId)),
            checkBusinessCode = false
        )
        val data = root.obj("data") ?: return null
        val info = data.obj("playInfo") ?: data
        val songId = info.long("songId") ?: info.str("songId")?.toLongOrNull() ?: 0L
        val statusStr = info.str("playStatus") ?: info.str("status") ?: ""
        val isPlaying = statusStr.equals("PLAY", ignoreCase = true) ||
            statusStr.equals("PLAYING", ignoreCase = true) ||
            (info.bool("playing") == true)
        val progress = info.long("progress") ?: info.long("currentProgress") ?: 0L
        val seq = info.long("clientSeq") ?: 0L
        return ListenTogetherPlayInfo(
            roomId = roomId,
            songId = songId,
            isPlaying = isPlaying,
            progressMs = progress,
            clientSeq = seq
        )
    }

    /** 上报心跳保活与当前进度 */
    suspend fun sendHeartbeat(
        roomId: String,
        songId: Long,
        isPlaying: Boolean,
        progressMs: Long
    ) {
        client.postEapi(
            apiPath = "/api/listen/together/heartbeat",
            params = mapOf(
                "roomId" to JsonPrimitive(roomId),
                "songId" to JsonPrimitive(songId),
                "playStatus" to JsonPrimitive(if (isPlaying) "PLAY" else "PAUSE"),
                "progress" to JsonPrimitive(progressMs)
            ),
            checkBusinessCode = false
        )
    }

    /** 上报播放/暂停/切歌/拖拽进度指令给房间内对方 */
    suspend fun reportPlayCommand(
        roomId: String,
        commandType: String,
        trackId: Long,
        progressMs: Long,
        isPlaying: Boolean,
        clientSeq: Long
    ) {
        val cmdInfo = buildJsonObject {
            put("commandType", JsonPrimitive(commandType))
            put("progress", JsonPrimitive(progressMs))
            put("playStatus", JsonPrimitive(if (isPlaying) "PLAY" else "PAUSE"))
            put("formerSongId", JsonPrimitive(trackId.toString()))
            put("targetSongId", JsonPrimitive(trackId.toString()))
            put("clientSeq", JsonPrimitive(clientSeq))
        }
        client.postEapi(
            apiPath = "/api/listen/together/play/command/report",
            params = mapOf(
                "roomId" to JsonPrimitive(roomId),
                "commandInfo" to JsonPrimitive(cmdInfo.toString())
            ),
            checkBusinessCode = false
        )
    }

    /** 同步当前播放队列到一起听房间 */
    suspend fun syncPlaylist(roomId: String, trackIds: List<Long>, currentTrackId: Long, clientSeq: Long) {
        if (trackIds.isEmpty()) return
        val idsStr = trackIds.take(100).joinToString(",")
        val cmdInfo = buildJsonObject {
            put("commandType", JsonPrimitive("REPLACE"))
            put("version", JsonPrimitive(buildJsonObject {
                put("userId", JsonPrimitive(0))
                put("version", JsonPrimitive(clientSeq))
            }.toString()))
            put("anchorSongId", JsonPrimitive(currentTrackId.toString()))
            put("anchorPosition", JsonPrimitive(-1))
            put("randomList", JsonPrimitive(idsStr))
            put("displayList", JsonPrimitive(idsStr))
        }
        client.postEapi(
            apiPath = "/api/listen/together/sync/list/command/report",
            params = mapOf(
                "roomId" to JsonPrimitive(roomId),
                "playlistParam" to JsonPrimitive(cmdInfo.toString())
            ),
            checkBusinessCode = false
        )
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

    private fun parseMembers(roomObj: JsonObject): List<ListenTogetherMember> {
        val usersArr = roomObj.arr("roomUsers") ?: roomObj.arr("users") ?: return emptyList()
        return usersArr.mapNotNull { elem ->
            val u = elem as? JsonObject ?: return@mapNotNull null
            val uid = u.long("userId") ?: u.long("id") ?: return@mapNotNull null
            ListenTogetherMember(
                userId = uid,
                nickname = u.str("nickname") ?: "听友",
                avatarUrl = normalizeHttps(u.str("avatarUrl")).orEmpty()
            )
        }
    }
}
