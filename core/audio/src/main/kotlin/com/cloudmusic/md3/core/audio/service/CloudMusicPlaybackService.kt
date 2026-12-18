package com.cloudmusic.md3.core.audio.service

import android.app.PendingIntent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.logger.CloudLogger
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Foreground Media3 playback service providing the native Android Media Notification Card
 * with full Previous / Play-Pause / Next controls wired to [PlayerController].
 */
@AndroidEntryPoint
class CloudMusicPlaybackService : MediaSessionService() {
    private val log = CloudLogger.tagged("core:audio:service")

    @Inject
    lateinit var exoPlayer: ExoPlayer

    @Inject
    lateinit var playerController: PlayerController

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

        // ForwardingPlayer exposes Next/Prev commands to the system Notification Card & Lockscreen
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

        val builder = MediaSession.Builder(this, sessionPlayer)
            .setId("cloudmusic_md3_session")
        if (sessionActivity != null) {
            builder.setSessionActivity(sessionActivity)
        }
        mediaSession = builder.build()
        log.i("CloudMusicPlaybackService created with Next/Prev notification controls")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        log.i("CloudMusicPlaybackService destroyed")
        super.onDestroy()
    }
}
