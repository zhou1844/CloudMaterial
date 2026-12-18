package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.ChorusSegment
import com.cloudmusic.md3.core.model.LyricDocument
import com.cloudmusic.md3.core.model.LyricLine
import com.cloudmusic.md3.core.model.LyricWord
import com.cloudmusic.md3.core.model.PlaybackUrl
import com.cloudmusic.md3.core.model.PlaylistDetail
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmException
import com.cloudmusic.md3.core.ncm.client.NcmHttpClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

class SongAndLyricApi(private val client: NcmHttpClient) {
    private val log = CloudLogger.tagged("ncm-api:song")

    /** 拉取歌单详情并补全完整曲目 */
    suspend fun fetchPlaylistDetail(playlistId: Long): PlaylistDetail {
        val root = client.postEapi(
            apiPath = "/api/v6/playlist/detail",
            params = mapOf(
                "id" to JsonPrimitive(playlistId),
                "n" to JsonPrimitive(1000),
                "s" to JsonPrimitive(8)
            )
        )
        val plObj = root.obj("playlist") ?: throw NcmException.DecodeError("missing playlist object")
        val summary = JsonParsers.parsePlaylistSummary(plObj)
            ?: throw NcmException.DecodeError("invalid playlist summary")
        val tags = plObj.arr("tags")?.mapNotNull { it.jsonPrimitive.content } ?: emptyList()

        val directTracks = plObj.arr("tracks")
            ?.mapNotNull { (it as? JsonObject)?.let { o -> JsonParsers.parseTrack(o) } }
            .orEmpty()

        val allIds = plObj.arr("trackIds")
            ?.mapNotNull { (it as? JsonObject)?.long("id") }
            .orEmpty()

        val tracks = if (allIds.size > directTracks.size) {
            fetchTrackDetailsBatched(allIds)
        } else {
            directTracks
        }
        return PlaylistDetail(summary = summary, tracks = tracks, tags = tags)
    }

    /** 按 400 首分批补全歌曲详情 */
    suspend fun fetchTrackDetailsBatched(trackIds: List<Long>): List<Track> {
        if (trackIds.isEmpty()) return emptyList()
        val result = ArrayList<Track>(trackIds.size)
        for (chunk in trackIds.chunked(400)) {
            val cParam = chunk.joinToString(prefix = "[", postfix = "]") { """{"id":$it}""" }
            val root = client.postEapi(
                apiPath = "/api/v3/song/detail",
                params = mapOf("c" to JsonPrimitive(cParam))
            )
            val songs = root.arr("songs") ?: continue
            songs.mapNotNullTo(result) { (it as? JsonObject)?.let { o -> JsonParsers.parseTrack(o) } }
        }
        return result
    }

    /** 拉取指定音质播放链接（无音源时自动逐级降级） */
    suspend fun fetchPlaybackUrl(
        trackId: Long,
        preferredQuality: AudioQuality
    ): PlaybackUrl {
        val candidateLevels = AudioQuality.entries
            .filter { it.fallbackOrder <= preferredQuality.fallbackOrder }
            .sortedByDescending { it.fallbackOrder }

        var lastError: Throwable? = null
        for (quality in candidateLevels) {
            try {
                val url = requestSingleUrl(trackId, quality)
                if (url != null) {
                    if (quality != preferredQuality) {
                        log.i("Quality fallback for track=$trackId: ${preferredQuality.apiLevel} -> ${quality.apiLevel}")
                    }
                    return url
                }
            } catch (t: Throwable) {
                lastError = t
                log.w("Failed fetching url track=$trackId quality=${quality.apiLevel}: ${t.message}")
            }
        }
        throw lastError ?: NcmException.BusinessError(-1, "该歌曲暂无可用音源或需要黑胶 VIP 权限")
    }

    private suspend fun requestSingleUrl(trackId: Long, quality: AudioQuality): PlaybackUrl? {
        val root = client.postEapi(
            apiPath = "/api/song/enhance/player/url/v1",
            params = mapOf(
                "ids" to JsonPrimitive("[$trackId]"),
                "level" to JsonPrimitive(quality.apiLevel),
                "encodeType" to JsonPrimitive("flac")
            )
        )
        val item = root.arr("data")?.firstOrNull() as? JsonObject ?: return null
        val url = normalizeHttps(item.str("url")) ?: return null
        val freeTrialInfo = item.obj("freeTrialInfo")
        val isTrial = freeTrialInfo != null && (freeTrialInfo.long("end") ?: 0L) > 0L

        val rawLevel = item.str("level")?.takeIf { it.isNotBlank() }
        val br = item.int("br") ?: 0
        val fmt = item.str("type")?.lowercase() ?: "mp3"
        val resolvedQuality = if (rawLevel != null) {
            AudioQuality.fromApiLevel(rawLevel)
        } else {
            when {
                fmt == "flac" && br >= 1_200_000 -> AudioQuality.HIRES
                fmt == "flac" || br >= 700_000 -> AudioQuality.LOSSLESS
                br >= 300_000 -> AudioQuality.EXHIGH
                br >= 180_000 -> AudioQuality.HIGHER
                else -> quality
            }
        }

        return PlaybackUrl(
            trackId = trackId,
            url = url,
            bitrate = br,
            sizeBytes = item.long("size") ?: 0L,
            format = fmt,
            actualQuality = resolvedQuality,
            isTrial = isTrial,
            md5 = item.str("md5")
        )
    }

    /** Fetches chorus (高潮片段) timestamps for progress bar highlighting. */
    suspend fun fetchChorusSegments(trackId: Long): List<ChorusSegment> {
        return runCatching {
            val root = client.postEapi(
                apiPath = "/api/song/chorus",
                params = mapOf("ids" to JsonPrimitive("[$trackId]"))
            )
            root.arr("chorus")?.mapNotNull { elem ->
                val o = elem as? JsonObject ?: return@mapNotNull null
                val start = o.long("startTime") ?: return@mapNotNull null
                val end = o.long("endTime") ?: return@mapNotNull null
                ChorusSegment(startMs = start, endMs = end).takeIf { it.isValid }
            }.orEmpty()
        }.getOrElse {
            log.d("Chorus unavailable for track=$trackId: ${it.message}")
            emptyList()
        }
    }

    /** 拉取并解析逐字/逐行歌词、翻译与罗马音 */
    suspend fun fetchLyrics(trackId: Long): LyricDocument {
        val root = client.postEapi(
            apiPath = "/api/song/lyric/v1",
            params = mapOf(
                "id" to JsonPrimitive(trackId),
                "cp" to JsonPrimitive(false),
                "lv" to JsonPrimitive(-1),
                "tv" to JsonPrimitive(-1),
                "rv" to JsonPrimitive(-1),
                "yv" to JsonPrimitive(-1),
                "ytv" to JsonPrimitive(-1),
                "yrv" to JsonPrimitive(-1)
            )
        )
        val yrcRaw = root.obj("yrc")?.str("lyric").orEmpty()
        val lrcRaw = root.obj("lrc")?.str("lyric").orEmpty()
        val tLrcRaw = root.obj("ytlrc")?.str("lyric").takeUnless { it.isNullOrBlank() }
            ?: root.obj("tlyric")?.str("lyric").orEmpty()
        val romaRaw = root.obj("yromalrc")?.str("lyric").takeUnless { it.isNullOrBlank() }
            ?: root.obj("romalrc")?.str("lyric").orEmpty()
        val isInstrumental = root.bool("pureMusic") == true || (yrcRaw.isBlank() && lrcRaw.isBlank())
        return LyricParser.parse(
            trackId = trackId,
            lrcRaw = lrcRaw,
            translatedRaw = tLrcRaw,
            romanizedRaw = romaRaw,
            yrcRaw = yrcRaw,
            isInstrumental = isInstrumental
        )
    }
}

object LyricParser {
    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val YRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val YRC_WORD_REGEX = Regex("""\((\d+),(\d+),\d+\)([^(]*)""")

    fun parse(
        trackId: Long,
        lrcRaw: String,
        translatedRaw: String = "",
        romanizedRaw: String = "",
        yrcRaw: String = "",
        isInstrumental: Boolean = false
    ): LyricDocument {
        val translations = parseAuxiliaryLines(translatedRaw)
        val romanizations = parseAuxiliaryLines(romanizedRaw)

        val yrcLines = parseYrcLines(yrcRaw)
        if (yrcLines.isNotEmpty()) {
            val enriched = yrcLines.map { line ->
                line.copy(
                    translatedText = findNearest(translations, line.timeMs, toleranceMs = 1500L),
                    romanizedText = findNearest(romanizations, line.timeMs, toleranceMs = 1500L)
                )
            }
            return LyricDocument(
                trackId = trackId,
                lines = enriched,
                isInstrumental = isInstrumental,
                hasTranslation = enriched.any { !it.translatedText.isNullOrBlank() },
                hasRomanization = enriched.any { !it.romanizedText.isNullOrBlank() },
                isVerbatim = true
            )
        }

        val primary = parseLrcMap(lrcRaw).sortedBy { it.first }
        if (primary.isEmpty()) {
            return LyricDocument(trackId = trackId, lines = emptyList(), isInstrumental = isInstrumental)
        }

        val lines = primary.mapIndexed { idx, (timeMs, text) ->
            val nextTime = primary.getOrNull(idx + 1)?.first ?: (timeMs + 4500L)
            val lineDuration = (nextTime - timeMs).coerceIn(600L, 12_000L)
            val syntheticWords = synthesizeWords(text, timeMs, lineDuration)
            LyricLine(
                timeMs = timeMs,
                endMs = timeMs + lineDuration,
                text = text,
                translatedText = findNearest(translations, timeMs, toleranceMs = 400L),
                romanizedText = findNearest(romanizations, timeMs, toleranceMs = 400L),
                words = syntheticWords
            )
        }
        return LyricDocument(
            trackId = trackId,
            lines = lines,
            isInstrumental = isInstrumental,
            hasTranslation = lines.any { !it.translatedText.isNullOrBlank() },
            hasRomanization = lines.any { !it.romanizedText.isNullOrBlank() },
            isVerbatim = false
        )
    }

    private fun parseYrcLines(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val result = ArrayList<LyricLine>()
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("{")) continue
            val m = YRC_LINE_REGEX.matchEntire(trimmed) ?: continue
            val lineStart = m.groupValues[1].toLongOrNull() ?: continue
            val lineDur = m.groupValues[2].toLongOrNull() ?: 0L
            val body = m.groupValues[3]
            val words = YRC_WORD_REGEX.findAll(body).mapNotNull { wm ->
                val wStart = wm.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val wDur = wm.groupValues[2].toLongOrNull() ?: 0L
                val wText = wm.groupValues[3]
                if (wText.isEmpty()) null else LyricWord(wStart, wDur, wText)
            }.toList()
            val fullText = if (words.isNotEmpty()) words.joinToString("") { it.text }.trim() else body.trim()
            if (fullText.isEmpty()) continue
            result.add(
                LyricLine(
                    timeMs = lineStart,
                    endMs = lineStart + lineDur.coerceAtLeast(1L),
                    text = fullText,
                    words = words
                )
            )
        }
        return result.sortedBy { it.timeMs }
    }

    /** 兼容解析 LRC 与 YRC 格式的翻译/罗马音轨道 */
    private fun parseAuxiliaryLines(raw: String): List<Pair<Long, String>> {
        if (raw.isBlank()) return emptyList()
        val lrc = parseLrcMap(raw)
        if (lrc.isNotEmpty()) return lrc.sortedBy { it.first }
        // 兜底解析 YRC 格式副轨
        val yrc = parseYrcLines(raw)
        return yrc.map { it.timeMs to it.text }
    }

    /** 为普通 LRC 生成均匀逐字时间戳以支持逐字高亮 */
    private fun synthesizeWords(text: String, startMs: Long, durationMs: Long): List<LyricWord> {
        if (text.isEmpty()) return emptyList()
        val count = text.length
        val step = durationMs.toDouble() / count.toDouble()
        return List(count) { i ->
            val wStart = startMs + (i * step).toLong()
            val wDur = step.toLong().coerceAtLeast(40L)
            LyricWord(wStart, wDur, text[i].toString())
        }
    }

    private fun parseLrcMap(raw: String): List<Pair<Long, String>> {
        if (raw.isBlank()) return emptyList()
        val result = ArrayList<Pair<Long, String>>()
        for (line in raw.lineSequence()) {
            val matches = TIMESTAMP_REGEX.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.replace(TIMESTAMP_REGEX, "").trim()
            if (text.isEmpty()) continue
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> fracRaw.toLong() * 100L
                    2 -> fracRaw.toLong() * 10L
                    else -> fracRaw.take(3).toLong()
                }
                result.add(min * 60_000L + sec * 1_000L + ms to text)
            }
        }
        return result
    }

    private fun findNearest(list: List<Pair<Long, String>>, targetMs: Long, toleranceMs: Long): String? {
        if (list.isEmpty()) return null
        var best: String? = null
        var bestDiff = Long.MAX_VALUE
        for ((t, text) in list) {
            val diff = kotlin.math.abs(t - targetMs)
            if (diff <= toleranceMs && diff < bestDiff) {
                bestDiff = diff
                best = text
            }
        }
        return best
    }
}
