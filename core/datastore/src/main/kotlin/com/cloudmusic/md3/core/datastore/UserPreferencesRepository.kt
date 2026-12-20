package com.cloudmusic.md3.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cloudmusic.md3.core.model.AudioEffectConfig
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.PlayMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cloudmusic_user_preferences"
)

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    DARK("深色模式"),
    LIGHT("浅色模式")
}

enum class ProgressBarStyle(val label: String, val subtitle: String) {
    CAPSULE("经典胶囊", "圆润厚实胶囊轨道与弹性圆点滑块"),
    MINIMAL("极简细线", "纤细精致极简线条，聚焦封面视觉"),
    EQUALIZER("律动柱状", "频谱柱状刻度进度条，随节奏律动")
}

data class UserPreferences(
    val preferredQuality: AudioQuality = AudioQuality.LOSSLESS,
    val downloadQuality: AudioQuality = AudioQuality.LOSSLESS,
    val autoDownloadLyrics: Boolean = true,
    val downloadTreeUri: String? = null,
    val downloadFolderDisplay: String = "Music/CloudMusicMD3",
    val playMode: PlayMode = PlayMode.SEQUENCE,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicCoverColorEnabled: Boolean = true,
    val customSeedColorArgb: Long = 0xFFE63946L,
    val splashImagePath: String? = null,
    val progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    val showRomanizedLyrics: Boolean = true,
    val showTranslatedLyrics: Boolean = true,
    val desktopLyricsEnabled: Boolean = false,
    val desktopLyricsLocked: Boolean = false,
    val desktopLyricsOpacity: Float = 0.90f,
    val allowMixWithOtherApps: Boolean = false,
    val openPlayerOnTrackClick: Boolean = true,
    val audioEffectConfig: AudioEffectConfig = AudioEffectConfig(),
    val lastLoggedInUserId: Long? = null
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }

    val preferences: Flow<UserPreferences> = context.userPrefsDataStore.data.map { prefs ->
        val quality = AudioQuality.fromApiLevel(prefs[KEY_QUALITY])
        val dlQuality = AudioQuality.fromApiLevel(prefs[KEY_DOWNLOAD_QUALITY] ?: prefs[KEY_QUALITY])
        val playMode = runCatching {
            PlayMode.valueOf(prefs[KEY_PLAY_MODE] ?: PlayMode.SEQUENCE.name)
        }.getOrDefault(PlayMode.SEQUENCE)
        val themeMode = runCatching {
            ThemeMode.valueOf(prefs[KEY_THEME_MODE] ?: ThemeMode.DARK.name)
        }.getOrDefault(ThemeMode.DARK)
        val progressBarStyle = runCatching {
            ProgressBarStyle.valueOf(prefs[KEY_PROGRESS_BAR_STYLE] ?: ProgressBarStyle.CAPSULE.name)
        }.getOrDefault(ProgressBarStyle.CAPSULE)
        val eqConfig = prefs[KEY_AUDIO_EFFECT]?.let { raw ->
            runCatching { json.decodeFromString<AudioEffectConfig>(raw) }.getOrNull()
        } ?: AudioEffectConfig()
        val uid = prefs[KEY_LAST_UID]?.toLongOrNull()

        UserPreferences(
            preferredQuality = quality,
            downloadQuality = dlQuality,
            autoDownloadLyrics = prefs[KEY_AUTO_DOWNLOAD_LYRICS] ?: true,
            downloadTreeUri = prefs[KEY_DOWNLOAD_TREE_URI]?.takeIf { it.isNotBlank() },
            downloadFolderDisplay = prefs[KEY_DOWNLOAD_FOLDER_DISPLAY] ?: "Music/CloudMusicMD3",
            playMode = playMode,
            themeMode = themeMode,
            dynamicCoverColorEnabled = prefs[KEY_DYNAMIC_COLOR] ?: true,
            customSeedColorArgb = prefs[KEY_CUSTOM_SEED_COLOR] ?: 0xFFE63946L,
            splashImagePath = prefs[KEY_SPLASH_IMAGE]?.takeIf { it.isNotBlank() },
            progressBarStyle = progressBarStyle,
            showRomanizedLyrics = prefs[KEY_SHOW_ROMA_LYRICS] ?: true,
            showTranslatedLyrics = prefs[KEY_SHOW_TRANS_LYRICS] ?: true,
            desktopLyricsEnabled = prefs[KEY_DESKTOP_LYRICS_ENABLED] ?: false,
            desktopLyricsLocked = prefs[KEY_DESKTOP_LYRICS_LOCKED] ?: false,
            desktopLyricsOpacity = (prefs[KEY_DESKTOP_LYRICS_OPACITY] ?: 0.90f).coerceIn(0f, 1f),
            allowMixWithOtherApps = prefs[KEY_ALLOW_MIX_PLAYBACK] ?: false,
            openPlayerOnTrackClick = prefs[KEY_OPEN_PLAYER_ON_TRACK_CLICK] ?: true,
            audioEffectConfig = eqConfig,
            lastLoggedInUserId = uid
        )
    }

    suspend fun setPreferredQuality(quality: AudioQuality) {
        context.userPrefsDataStore.edit { it[KEY_QUALITY] = quality.apiLevel }
    }

    suspend fun setDownloadQuality(quality: AudioQuality) {
        context.userPrefsDataStore.edit { it[KEY_DOWNLOAD_QUALITY] = quality.apiLevel }
    }

    suspend fun setAutoDownloadLyrics(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_AUTO_DOWNLOAD_LYRICS] = enabled }
    }

    suspend fun setDownloadFolder(treeUri: String?, displayLabel: String) {
        context.userPrefsDataStore.edit { prefs ->
            if (treeUri.isNullOrBlank()) {
                prefs.remove(KEY_DOWNLOAD_TREE_URI)
                prefs[KEY_DOWNLOAD_FOLDER_DISPLAY] = "Music/CloudMusicMD3"
            } else {
                prefs[KEY_DOWNLOAD_TREE_URI] = treeUri
                prefs[KEY_DOWNLOAD_FOLDER_DISPLAY] = displayLabel
            }
        }
    }

    suspend fun setPlayMode(mode: PlayMode) {
        context.userPrefsDataStore.edit { it[KEY_PLAY_MODE] = mode.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.userPrefsDataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDynamicCoverColorEnabled(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setCustomSeedColorArgb(argb: Long) {
        context.userPrefsDataStore.edit { it[KEY_CUSTOM_SEED_COLOR] = argb }
    }

    suspend fun setProgressBarStyle(style: ProgressBarStyle) {
        context.userPrefsDataStore.edit { it[KEY_PROGRESS_BAR_STYLE] = style.name }
    }

    suspend fun setShowRomanizedLyrics(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_SHOW_ROMA_LYRICS] = enabled }
    }

    suspend fun setShowTranslatedLyrics(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_SHOW_TRANS_LYRICS] = enabled }
    }

    suspend fun setDesktopLyricsEnabled(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_DESKTOP_LYRICS_ENABLED] = enabled }
    }

    suspend fun setDesktopLyricsLocked(locked: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_DESKTOP_LYRICS_LOCKED] = locked }
    }

    suspend fun setDesktopLyricsOpacity(opacity: Float) {
        context.userPrefsDataStore.edit { it[KEY_DESKTOP_LYRICS_OPACITY] = opacity.coerceIn(0f, 1f) }
    }

    suspend fun setAllowMixWithOtherApps(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_ALLOW_MIX_PLAYBACK] = enabled }
    }

    suspend fun setOpenPlayerOnTrackClick(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[KEY_OPEN_PLAYER_ON_TRACK_CLICK] = enabled }
    }

    suspend fun setSplashImagePath(path: String?) {
        context.userPrefsDataStore.edit { prefs ->
            if (path.isNullOrBlank()) prefs.remove(KEY_SPLASH_IMAGE) else prefs[KEY_SPLASH_IMAGE] = path
        }
    }

    suspend fun setAudioEffectConfig(config: AudioEffectConfig) {
        context.userPrefsDataStore.edit { it[KEY_AUDIO_EFFECT] = json.encodeToString(config) }
    }

    suspend fun setLastLoggedInUserId(userId: Long?) {
        context.userPrefsDataStore.edit { prefs ->
            if (userId == null) prefs.remove(KEY_LAST_UID) else prefs[KEY_LAST_UID] = userId.toString()
        }
    }

    companion object {
        private val KEY_QUALITY = stringPreferencesKey("preferred_quality")
        private val KEY_DOWNLOAD_QUALITY = stringPreferencesKey("download_quality")
        private val KEY_AUTO_DOWNLOAD_LYRICS = booleanPreferencesKey("auto_download_lyrics")
        private val KEY_DOWNLOAD_TREE_URI = stringPreferencesKey("download_tree_uri")
        private val KEY_DOWNLOAD_FOLDER_DISPLAY = stringPreferencesKey("download_folder_display")
        private val KEY_PLAY_MODE = stringPreferencesKey("play_mode")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_cover_color")
        private val KEY_CUSTOM_SEED_COLOR = longPreferencesKey("custom_seed_color_argb")
        private val KEY_SPLASH_IMAGE = stringPreferencesKey("splash_image_path")
        private val KEY_PROGRESS_BAR_STYLE = stringPreferencesKey("progress_bar_style")
        private val KEY_SHOW_ROMA_LYRICS = booleanPreferencesKey("show_romanized_lyrics")
        private val KEY_SHOW_TRANS_LYRICS = booleanPreferencesKey("show_translated_lyrics")
        private val KEY_DESKTOP_LYRICS_ENABLED = booleanPreferencesKey("desktop_lyrics_enabled")
        private val KEY_DESKTOP_LYRICS_LOCKED = booleanPreferencesKey("desktop_lyrics_locked")
        private val KEY_DESKTOP_LYRICS_OPACITY = floatPreferencesKey("desktop_lyrics_opacity")
        private val KEY_ALLOW_MIX_PLAYBACK = booleanPreferencesKey("allow_mix_with_other_apps")
        private val KEY_OPEN_PLAYER_ON_TRACK_CLICK = booleanPreferencesKey("open_player_on_track_click")
        private val KEY_AUDIO_EFFECT = stringPreferencesKey("audio_effect_config")
        private val KEY_LAST_UID = stringPreferencesKey("last_logged_in_uid")
    }
}
