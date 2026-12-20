package com.cloudmusic.md3.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlayMode(val label: String) {
    SEQUENCE("列表循环"),
    SINGLE("单曲循环"),
    SHUFFLE("随机播放");

    fun next(): PlayMode = when (this) {
        SEQUENCE -> SHUFFLE
        SHUFFLE -> SINGLE
        SINGLE -> SEQUENCE
    }
}

@Serializable
data class EqPreset(
    val id: String,
    val name: String,
    /** 10 段均衡器增益值（-12dB ~ +12dB） */
    val bandGainsDb: List<Float>,
    val bassBoostLevel: Float = 0f,
    val virtualizerLevel: Float = 0f,
    val isBuiltIn: Boolean = true
) {
    companion object {
        val BAND_FREQUENCIES_HZ = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

        val BUILT_IN_PRESETS: List<EqPreset> = listOf(
            EqPreset("flat", "纯净原声", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
            EqPreset("bass", "超重低音", listOf(6.5f, 5.5f, 4.0f, 1.5f, 0f, 0f, 0.5f, 1.0f, 1.5f, 1.0f), bassBoostLevel = 0.65f),
            EqPreset("vocal", "人声清澈", listOf(-2.0f, -1.5f, -0.5f, 1.0f, 3.0f, 4.5f, 4.0f, 2.5f, 1.0f, 0f)),
            EqPreset("pop", "流行律动", listOf(1.5f, 2.5f, 2.0f, 0.5f, -0.5f, 0.5f, 2.0f, 3.0f, 2.5f, 1.5f)),
            EqPreset("rock", "摇滚现场", listOf(4.5f, 3.5f, 2.0f, -1.0f, -1.5f, 0.5f, 2.5f, 4.0f, 4.5f, 4.0f), bassBoostLevel = 0.3f),
            EqPreset("jazz", "爵士氛围", listOf(2.5f, 2.0f, 1.0f, 2.0f, -1.0f, -1.0f, 0.5f, 1.5f, 2.5f, 3.0f), virtualizerLevel = 0.25f),
            EqPreset("electronic", "电音脉冲", listOf(5.0f, 4.0f, 1.5f, -0.5f, -1.5f, 1.0f, 2.0f, 3.5f, 4.5f, 5.0f), bassBoostLevel = 0.5f),
            EqPreset("live", "沉浸 Live", listOf(2.0f, 1.5f, 0.5f, 1.0f, 2.0f, 2.5f, 3.0f, 2.5f, 3.0f, 2.0f), virtualizerLevel = 0.6f)
        )
    }
}

@Serializable
data class AudioEffectConfig(
    val enabled: Boolean = false,
    val activePresetId: String = "flat",
    val bandGainsDb: List<Float> = List(10) { 0f },
    val bassBoostLevel: Float = 0f,
    val virtualizerLevel: Float = 0f
)

enum class PlaybackSource {
    ONLINE,
    CLOUD_DISK,
    LOCAL_DOWNLOAD
}

data class SongListenerUser(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val reason: String = "",
    val isVip: Boolean = false,
    val vipLevel: Int = 0
)

data class SongListenersInfo(
    val trackId: Long,
    val onlineCount: Int,
    val countDisplay: String,
    val users: List<SongListenerUser> = emptyList()
)

data class PlayerState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playMode: PlayMode = PlayMode.SEQUENCE,
    val preferredQuality: AudioQuality = AudioQuality.LOSSLESS,
    val activePlaybackUrl: PlaybackUrl? = null,
    val chorusSegments: List<ChorusSegment> = emptyList(),
    val playbackSource: PlaybackSource = PlaybackSource.ONLINE,
    val errorMessage: String? = null
) {
    val hasActiveTrack: Boolean get() = currentTrack != null
}
