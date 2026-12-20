package com.cloudmusic.md3.core.audio.service

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.cloudmusic.md3.core.audio.DesktopLyricsOverlayManager
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.audio.R
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.logger.CloudLogger
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 前台 Media3 播放服务：提供系统通知栏与锁屏播控（含桌面歌词快捷开关） */
@AndroidEntryPoint
class CloudMusicPlaybackService : MediaSessionService() {
    private val log = CloudLogger.tagged("core:audio:service")
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Inject
    lateinit var exoPlayer: ExoPlayer

    @Inject
    lateinit var playerController: PlayerController

    @Inject
    lateinit var prefsRepo: UserPreferencesRepository

    @Inject
    lateinit var desktopLyricsOverlayManager: DesktopLyricsOverlayManager

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val sessionActivity = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        // 通过 ForwardingPlayer 向系统媒体卡片暴露上下曲控制
        val sessionPlayer = object : ForwardingPlayer(exoPlayer) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasNextMediaItem(): Boolean = playerController.playerState.value.queue.size > 1
            override fun hasPreviousMediaItem(): Boolean = playerController.playerState.value.queue.size > 1

            override fun seekToNext() {
                playerController.skipNext()
            }

            override fun seekToNextMediaItem() {
                playerController.skipNext()
            }

            override fun seekToPrevious() {
                playerController.skipPrevious()
            }

            override fun seekToPreviousMediaItem() {
                playerController.skipPrevious()
            }
        }

        val toggleLyricsCmd = SessionCommand(CMD_TOGGLE_DESKTOP_LYRICS, Bundle.EMPTY)

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val base = super.onConnect(session, controller)
                val sessionCommands = base.availableSessionCommands.buildUpon()
                    .add(toggleLyricsCmd)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(base.availablePlayerCommands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == CMD_TOGGLE_DESKTOP_LYRICS) {
                    serviceScope.launch {
                        val prefs = prefsRepo.preferences.first()
                        when {
                            prefs.desktopLyricsEnabled && prefs.desktopLyricsLocked -> {
                                prefsRepo.setDesktopLyricsLocked(false)
                            }
                            prefs.desktopLyricsEnabled -> {
                                prefsRepo.setDesktopLyricsLocked(false)
                                prefsRepo.setDesktopLyricsEnabled(false)
                            }
                            else -> {
                                if (desktopLyricsOverlayManager.canDrawOverlays()) {
                                    prefsRepo.setDesktopLyricsEnabled(true)
                                } else {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:$packageName")
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { startActivity(intent) }
                                }
                            }
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        val builder = MediaSession.Builder(this, sessionPlayer)
            .setId("cloudmusic_md3_session")
            .setCallback(callback)
        if (sessionActivity != null) {
            builder.setSessionActivity(sessionActivity)
        }
        val session = builder.build()
        mediaSession = session

        // 实时同步通知栏媒体卡片中的「桌面歌词」自定义按钮状态
        serviceScope.launch {
            prefsRepo.preferences.collect { prefs ->
                val label = when {
                    prefs.desktopLyricsEnabled && prefs.desktopLyricsLocked -> "解锁桌面歌词"
                    prefs.desktopLyricsEnabled -> "关闭桌面歌词"
                    else -> "开启桌面歌词"
                }
                val iconRes = if (prefs.desktopLyricsEnabled && prefs.desktopLyricsLocked) {
                    R.drawable.ic_md3_lock_open
                } else {
                    R.drawable.ic_md3_lyrics
                }
                val btn = CommandButton.Builder()
                    .setDisplayName(label)
                    .setIconResId(iconRes)
                    .setSessionCommand(toggleLyricsCmd)
                    .build()
                session.setCustomLayout(listOf(btn))
            }
        }
        log.i("CloudMusicPlaybackService created with Next/Prev + Desktop Lyrics notification controls")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        log.i("CloudMusicPlaybackService destroyed")
        super.onDestroy()
    }

    companion object {
        const val CMD_TOGGLE_DESKTOP_LYRICS = "com.cloudmusic.md3.TOGGLE_DESKTOP_LYRICS"
    }
}
