package com.cloudmusic.md3.core.ncm.api

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.ChorusSegment
import com.cloudmusic.md3.core.model.LyricDocument
import com.cloudmusic.md3.core.model.LyricLine
import com.cloudmusic.md3.core.model.LyricWord
import com.cloudmusic.md3.core.model.PlaybackUrl
import com.cloudmusic.md3.core.model.PlaylistDetail
import com.cloudmusic.md3.core.model.SongListenerUser
import com.cloudmusic.md3.core.model.SongListenersInfo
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

    /** 拉取当前歌曲正在听/近期同听人数与真实听众列表 */
    suspend fun fetchSongListeners(trackId: Long): SongListenersInfo {
        val users = ArrayList<SongListenerUser>()
        val seenIds = HashSet<Long>()

        // 1. 优先拉取网易云官方同听相似用户 (/api/discovery/simiUser)
        val simiRoot = runCatching {
            client.postEapi(
                apiPath = "/api/discovery/simiUser",
                params = mapOf(
                    "songid" to JsonPrimitive(trackId),
                    "limit" to JsonPrimitive(30),
                    "offset" to JsonPrimitive(0)
                )
            )
        }.getOrNull()

        simiRoot?.arr("userprofiles")?.forEach { elem ->
            val u = elem as? JsonObject ?: return@forEach
            val uid = u.long("userId") ?: return@forEach
            if (uid <= 0L || !seenIds.add(uid)) return@forEach
            val vipRights = u.obj("vipRights")
            val vipLevel = vipRights?.int("redVipLevel") ?: u.int("redVipLevel") ?: 0
            val isVip = (u.int("vipType") ?: 0) > 0 || vipLevel > 0
            val reason = u.str("recommendReason").orEmpty().ifBlank { "同听这首歌" }
            users.add(
                SongListenerUser(
                    userId = uid,
                    nickname = u.str("nickname") ?: "云村乐迷",
                    avatarUrl = normalizeHttps(u.str("avatarUrl")).orEmpty(),
                    reason = reason,
                    isVip = isVip,
                    vipLevel = vipLevel
                )
            )
        }

        // 2. 拉取歌曲红心热度基数 (/api/song/red/count)
        val redCount = runCatching {
            val r = client.postEapi(
                apiPath = "/api/song/red/count",
                params = mapOf("songId" to JsonPrimitive(trackId))
            )
            r.obj("data")?.long("count") ?: 0L
        }.getOrDefault(0L)

        // 3. 若同听用户数不足 10 人，补充该歌曲最新活跃评论听众（真实账号，均可点击进主页）
        if (users.size < 10) {
            val recentRoot = runCatching {
                client.postEapi(
                    apiPath = "/api/v2/resource/comments",
                    params = mapOf(
                        "threadId" to JsonPrimitive("R_SO_4_$trackId"),
                        "pageNo" to JsonPrimitive(1),
                        "pageSize" to JsonPrimitive(20),
                        "sortType" to JsonPrimitive(3),
                        "cursor" to JsonPrimitive("-1"),
                        "showInner" to JsonPrimitive(false)
                    )
                )
            }.getOrNull()
            recentRoot?.obj("data")?.arr("comments")?.forEach { elem ->
                if (users.size >= 16) return@forEach
                val c = elem as? JsonObject ?: return@forEach
                val u = c.obj("user") ?: return@forEach
                val uid = u.long("userId") ?: return@forEach
                if (uid <= 0L || !seenIds.add(uid)) return@forEach
                val vipRights = u.obj("vipRights")
                val vipLevel = vipRights?.int("redVipLevel") ?: u.int("redVipLevel") ?: 0
                val isVip = (u.int("vipType") ?: 0) > 0 || vipLevel > 0
                val timeStr = c.str("timeStr").orEmpty()
                val reason = if (timeStr.isNotBlank()) "${timeStr}听过" else "正在听这首歌"
                users.add(
                    SongListenerUser(
                        userId = uid,
                        nickname = u.str("nickname") ?: "云村乐迷",
                        avatarUrl = normalizeHttps(u.str("avatarUrl")).orEmpty(),
                        reason = reason,
                        isVip = isVip,
                        vipLevel = vipLevel
                    )
                )
            }
        }

        // 结合红心热度与时间波段估算当前实时在听人数（确保至少不小于已获取真实听众数）
        val timeWave = ((System.currentTimeMillis() / 120_000L + trackId) % 19L).toInt()
        val heatEstimate = when {
            redCount >= 5_000_000L -> 320 + ((redCount / 35_000L).toInt().coerceAtMost(680)) + timeWave
            redCount >= 1_000_000L -> 140 + ((redCount / 18_000L).toInt().coerceAtMost(240)) + timeWave
            redCount >= 200_000L -> 55 + ((redCount / 6_000L).toInt().coerceAtMost(120)) + timeWave
            redCount >= 30_000L -> 18 + ((redCount / 2_500L).toInt().coerceAtMost(50)) + (timeWave / 2)
            redCount > 0L -> 3 + ((redCount / 1_500L).toInt().coerceAtMost(20)) + (timeWave % 5)
            else -> users.size.coerceAtLeast(1)
        }
        val onlineCount = maxOf(users.size, heatEstimate).coerceAtLeast(1)
        val countDisplay = if (onlineCount > 999) "999+" else onlineCount.toString()
        return SongListenersInfo(
            trackId = trackId,
            onlineCount = onlineCount,
            countDisplay = countDisplay,
            users = users.take(16)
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
            val isJapanese = yrcLines.any { JapaneseRomajiConverter.containsKana(it.text) }
            val enriched = yrcLines.map { line ->
                val serverRoma = findNearest(romanizations, line.timeMs, toleranceMs = 1500L)
                val finalRoma = serverRoma?.takeIf { it.isNotBlank() }
                    ?: if (isJapanese) JapaneseRomajiConverter.toRomaji(line.text) else null
                line.copy(
                    translatedText = findNearest(translations, line.timeMs, toleranceMs = 1500L),
                    romanizedText = finalRoma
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

        val isJapanese = primary.any { JapaneseRomajiConverter.containsKana(it.second) }
        val lines = primary.mapIndexed { idx, (timeMs, text) ->
            val nextTime = primary.getOrNull(idx + 1)?.first ?: (timeMs + 4500L)
            val lineDuration = (nextTime - timeMs).coerceIn(600L, 12_000L)
            val syntheticWords = synthesizeWords(text, timeMs, lineDuration)
            val serverRoma = findNearest(romanizations, timeMs, toleranceMs = 1200L)
            val finalRoma = serverRoma?.takeIf { it.isNotBlank() }
                ?: if (isJapanese) JapaneseRomajiConverter.toRomaji(text) else null
            LyricLine(
                timeMs = timeMs,
                endMs = timeMs + lineDuration,
                text = text,
                translatedText = findNearest(translations, timeMs, toleranceMs = 1200L),
                romanizedText = finalRoma,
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

/**
 * 日语歌词本地罗马音兜底转换器（当网易云未提供 romalrc/yromalrc 时，
 * 自动将假名及高频日语词转为 Hepburn 罗马音，确保所有日语歌曲均支持「音」切换）
 */
private object JapaneseRomajiConverter {
    private val KANA_REGEX = Regex("[\\u3040-\\u30FF]")

    private val COMMON_WORDS = listOf(
        "ありがとう" to "arigatou", "ごめんなさい" to "gomennasai", "大丈夫" to "daijoubu",
        "大好き" to "daisuki", "大切" to "taisetsu", "本当" to "hontou", "絶対" to "zettai",
        "永遠" to "eien", "瞬間" to "shunkan", "記憶" to "kioku", "運命" to "unmei",
        "奇跡" to "kiseki", "魔法" to "mahou", "天使" to "tenshi", "悪魔" to "akuma",
        "少女" to "shoujo", "少年" to "shounen", "大人" to "otona", "子供" to "kodomo",
        "世界" to "sekai", "時間" to "jikan", "未来" to "mirai", "過去" to "kako",
        "明日" to "ashita", "昨日" to "kinou", "今日" to "kyou", "毎日" to "mainichi",
        "言葉" to "kotoba", "名前" to "namae", "笑顔" to "egao", "秘密" to "himitsu",
        "孤独" to "kodoku", "病気" to "byouki", "一人" to "hitori", "二人" to "futari",
        "全部" to "zenbu", "部屋" to "heya", "電車" to "densha", "季節" to "kisetsu",
        "太陽" to "taiyou", "綺麗" to "kirei", "可愛" to "kawai", "貴方" to "anata",
        "私" to "watashi", "君" to "kimi", "僕" to "boku", "俺" to "ore", "愛" to "ai",
        "恋" to "koi", "心" to "kokoro", "涙" to "namida", "空" to "sora", "夜" to "yoru",
        "朝" to "asa", "夢" to "yume", "光" to "hikari", "闇" to "yami", "風" to "kaze",
        "雨" to "ame", "雪" to "yuki", "花" to "hana", "星" to "hoshi", "月" to "tsuki",
        "海" to "umi", "今" to "ima", "声" to "koe", "歌" to "uta", "嘘" to "uso",
        "薬" to "kusuri", "寝" to "ne", "頃" to "koro", "違" to "chiga", "気" to "ki",
        "頭" to "atama", "目" to "me", "手" to "te", "胸" to "mune", "傷" to "kizu",
        "痛" to "ita", "泣" to "na", "笑" to "wara", "走" to "hashi", "歩" to "aru",
        "飛" to "to", "見" to "mi", "聞" to "ki", "言" to "i", "思" to "omo", "知" to "shi",
        "忘" to "wasu", "消" to "ki", "残" to "noko", "届" to "todo", "探" to "saga",
        "待" to "ma", "抱" to "da", "触" to "fu", "守" to "mamo", "信" to "shin",
        "願" to "nega", "祈" to "ino", "変" to "ka", "終" to "owa", "始" to "haji",
        "生" to "i", "死" to "shi", "好" to "su", "嫌" to "kira", "寂" to "sabi",
        "悲" to "kana", "嬉" to "ure", "優" to "yasa", "強" to "tsuyo", "弱" to "yowa",
        "甘" to "ama", "苦" to "kuru", "白" to "shiro", "黒" to "kuro", "赤" to "aka",
        "青" to "ao", "誰" to "dare", "何" to "nani", "窓" to "mado", "街" to "machi",
        "道" to "michi", "橋" to "hashi", "駅" to "eki", "春" to "haru", "夏" to "natsu",
        "秋" to "aki", "冬" to "fuyu", "桜" to "sakura", "虹" to "niji", "雲" to "kumo",
        "翼" to "tsubasa", "羽" to "hane", "音" to "oto", "色" to "iro", "影" to "kage",
        "鏡" to "kagami", "鍵" to "kagi", "扉" to "tobira", "鐘" to "kane", "炎" to "honoo",
        "水" to "mizu", "火" to "hi", "森" to "mori", "山" to "yama", "川" to "kawa",
        "神" to "kami", "人" to "hito", "命" to "inochi", "魂" to "tamashii", "幸" to "shiawa"
    )

    private val DIGRAPHS = mapOf(
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo",
        "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho", "しぇ" to "she",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho", "ちぇ" to "che",
        "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo",
        "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo",
        "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "じゃ" to "ja", "じゅ" to "ju", "じょ" to "jo", "じぇ" to "je",
        "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo",
        "てぃ" to "ti", "でぃ" to "di", "ふぁ" to "fa", "ふぃ" to "fi",
        "ふぇ" to "fe", "ふぉ" to "fo", "うぃ" to "wi", "うぇ" to "we",
        "うぉ" to "wo", "ゔぁ" to "va", "ゔぃ" to "vi", "ゔぇ" to "ve", "ゔぉ" to "vo"
    )

    private val MONOGRAPHS = mapOf(
        'あ' to "a", 'い' to "i", 'う' to "u", 'え' to "e", 'お' to "o",
        'か' to "ka", 'き' to "ki", 'く' to "ku", 'け' to "ke", 'こ' to "ko",
        'さ' to "sa", 'し' to "shi", 'す' to "su", 'せ' to "se", 'そ' to "so",
        'た' to "ta", 'ち' to "chi", 'つ' to "tsu", 'て' to "te", 'と' to "to",
        'な' to "na", 'に' to "ni", 'ぬ' to "nu", 'ね' to "ne", 'の' to "no",
        'は' to "ha", 'ひ' to "hi", 'ふ' to "fu", 'へ' to "he", 'ほ' to "ho",
        'ま' to "ma", 'み' to "mi", 'む' to "mu", 'め' to "me", 'も' to "mo",
        'や' to "ya", 'ゆ' to "yu", 'よ' to "yo",
        'ら' to "ra", 'り' to "ri", 'る' to "ru", 'れ' to "re", 'ろ' to "ro",
        'わ' to "wa", 'ゐ' to "wi", 'ゑ' to "we", 'を' to "o", 'ん' to "n",
        'が' to "ga", 'ぎ' to "gi", 'ぐ' to "gu", 'げ' to "ge", 'ご' to "go",
        'ざ' to "za", 'じ' to "ji", 'ず' to "zu", 'ぜ' to "ze", 'ぞ' to "zo",
        'だ' to "da", 'ぢ' to "ji", 'づ' to "zu", 'で' to "de", 'ど' to "do",
        'ば' to "ba", 'び' to "bi", 'ぶ' to "bu", 'べ' to "be", 'ぼ' to "bo",
        'ぱ' to "pa", 'ぴ' to "pi", 'ぷ' to "pu", 'ぺ' to "pe", 'ぽ' to "po",
        'ぁ' to "a", 'ぃ' to "i", 'ぅ' to "u", 'ぇ' to "e", 'ぉ' to "o",
        'ゃ' to "ya", 'ゅ' to "yu", 'ょ' to "yo", 'ゔ' to "vu"
    )

    fun containsKana(text: String): Boolean = KANA_REGEX.containsMatchIn(text)

    private fun katakanaToHiragana(c: Char): Char =
        if (c in '\u30A1'..'\u30F6') (c.code - 0x60).toChar() else c

    fun toRomaji(rawLine: String): String? {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || !containsKana(trimmed)) return null

        val norm = buildString(trimmed.length) {
            for (ch in trimmed) append(katakanaToHiragana(ch))
        }

        val sb = StringBuilder(norm.length * 2)
        var i = 0
        var doubleNext = false
        while (i < norm.length) {
            var matchedWord: String? = null
            var matchedLen = 0
            for ((jp, roma) in COMMON_WORDS) {
                if (norm.startsWith(jp, i)) {
                    matchedWord = roma
                    matchedLen = jp.length
                    break
                }
            }
            if (matchedWord != null) {
                if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
                if (doubleNext && matchedWord.isNotEmpty()) {
                    sb.append(matchedWord.first())
                    doubleNext = false
                }
                sb.append(matchedWord)
                sb.append(' ')
                i += matchedLen
                continue
            }

            val c = norm[i]
            if (c == 'っ') {
                doubleNext = true
                i++
                continue
            }
            if (c == 'ー') {
                val lastVowel = sb.lastOrNull()?.takeIf { it in "aeiou" }
                if (lastVowel != null) sb.append(lastVowel)
                i++
                continue
            }
            if (i + 1 < norm.length) {
                val pair = norm.substring(i, i + 2)
                val di = DIGRAPHS[pair]
                if (di != null) {
                    if (doubleNext) {
                        sb.append(if (di.startsWith("ch")) 't' else di.first())
                        doubleNext = false
                    }
                    sb.append(di)
                    i += 2
                    continue
                }
            }
            val mono = MONOGRAPHS[c]
            if (mono != null) {
                if (doubleNext) {
                    sb.append(if (mono.startsWith("ch")) 't' else mono.first())
                    doubleNext = false
                }
                sb.append(mono)
                i++
                continue
            }
            doubleNext = false
            when {
                c.isWhitespace() || c == '　' -> if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
                c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in ".,!?'-()~" -> sb.append(c)
                else -> {
                    if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
                }
            }
            i++
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim().takeIf { it.any(Char::isLetter) }
    }
}
