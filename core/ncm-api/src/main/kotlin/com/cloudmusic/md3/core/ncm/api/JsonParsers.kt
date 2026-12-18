package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.model.AlbumRef
import com.cloudmusic.md3.core.model.ArtistRef
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.Track
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

internal fun JsonObject.str(key: String): String? =
    this[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull

internal fun JsonObject.long(key: String): Long? =
    this[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.longOrNull

internal fun JsonObject.int(key: String): Int? =
    this[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull

internal fun JsonObject.bool(key: String): Boolean? =
    this[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.booleanOrNull

internal fun JsonObject.obj(key: String): JsonObject? =
    this[key]?.takeUnless { it is JsonNull } as? JsonObject

internal fun JsonObject.arr(key: String): JsonArray? =
    this[key]?.takeUnless { it is JsonNull } as? JsonArray

internal fun normalizeHttps(url: String?): String? {
    val clean = url?.takeIf { it.isNotBlank() }?.replaceFirst("http://", "https://") ?: return null
    // Strip low-res thumbnail query params (e.g. ?param=140y140) that NetEase CDN sometimes appends
    val qIdx = clean.indexOf('?')
    return if (qIdx > 0 && clean.contains("music.126.net")) {
        clean.substring(0, qIdx)
    } else {
        clean
    }
}

internal object JsonParsers {
    fun parseTrack(obj: JsonObject, isCloud: Boolean = false): Track? {
        val id = obj.long("id") ?: return null
        val name = obj.str("name") ?: "未知歌曲"

        val artistArray = obj.arr("ar") ?: obj.arr("artists")
        val artists = artistArray?.mapNotNull { elem ->
            val a = elem as? JsonObject ?: return@mapNotNull null
            ArtistRef(
                id = a.long("id") ?: 0L,
                name = a.str("name") ?: "未知歌手",
                avatarUrl = normalizeHttps(a.str("img1v1Url") ?: a.str("picUrl"))
            )
        }.orEmpty()

        val albumObj = obj.obj("al") ?: obj.obj("album")
        val album = AlbumRef(
            id = albumObj?.long("id") ?: 0L,
            name = albumObj?.str("name") ?: "",
            coverUrl = normalizeHttps(albumObj?.str("picUrl"))
        )

        val durationMs = obj.long("dt") ?: obj.long("duration") ?: 0L
        val privilege = obj.obj("privilege")
        val fee = privilege?.int("fee") ?: obj.int("fee") ?: 0
        val maxLevel = privilege?.str("maxBrLevel") ?: privilege?.str("playMaxBrLevel")
        val reason = obj.str("reason")?.takeIf { it.isNotBlank() }

        return Track(
            id = id,
            name = name,
            artists = artists,
            album = album,
            durationMs = durationMs,
            fee = fee,
            privilegeMaxLevel = maxLevel,
            reason = reason,
            isCloudTrack = isCloud
        )
    }

    fun parsePlaylistSummary(obj: JsonObject, ownerUid: Long? = null): PlaylistSummary? {
        val id = obj.long("id") ?: return null
        val name = obj.str("name") ?: "未命名歌单"
        val cover = normalizeHttps(obj.str("coverImgUrl") ?: obj.str("picUrl")).orEmpty()
        val creator = obj.obj("creator")
        val creatorId = creator?.long("userId") ?: obj.long("userId") ?: 0L
        val creatorName = creator?.str("nickname").orEmpty()
        val specialType = obj.int("specialType") ?: 0
        val isLiked = specialType == 5 && (ownerUid == null || creatorId == ownerUid)

        return PlaylistSummary(
            id = id,
            name = name,
            coverUrl = cover,
            trackCount = obj.int("trackCount") ?: 0,
            playCount = obj.long("playCount") ?: obj.long("playcount") ?: 0L,
            creatorName = creatorName,
            creatorId = creatorId,
            description = obj.str("description"),
            isSubscribed = obj.bool("subscribed") ?: false,
            isLikedPlaylist = isLiked
        )
    }

    fun parseArtist(obj: JsonObject): ArtistRef? {
        val id = obj.long("id") ?: return null
        return ArtistRef(
            id = id,
            name = obj.str("name") ?: "未知歌手",
            avatarUrl = normalizeHttps(obj.str("picUrl") ?: obj.str("img1v1Url"))
        )
    }

    fun parseAlbum(obj: JsonObject): AlbumRef? {
        val id = obj.long("id") ?: return null
        return AlbumRef(
            id = id,
            name = obj.str("name") ?: "未知专辑",
            coverUrl = normalizeHttps(obj.str("picUrl"))
        )
    }
}
