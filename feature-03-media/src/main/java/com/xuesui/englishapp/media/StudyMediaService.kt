package com.xuesui.englishapp.media

import android.app.PendingIntent
import android.content.Intent
import android.os.Process
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** One session/player for UI, background, notification and lock screen. No generation work. */
@androidx.annotation.OptIn(UnstableApi::class)
class StudyMediaService : MediaSessionService() {
    private lateinit var runtime: MediaPlayback
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    override fun onCreate() {
        super.onCreate()
        runtime = MediaRegistry.get(this).playback
        player = buildPlayer()
        val builder = MediaSession.Builder(this, controlled(player))
        packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            builder.setSessionActivity(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        session = builder.build()
        runtime.attach(this, player)
    }
    private fun buildPlayer() = ExoPlayer.Builder(this).build().apply {
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
        setHandleAudioBecomingNoisy(true)
        setWakeMode(C.WAKE_MODE_LOCAL)
        repeatMode = Player.REPEAT_MODE_OFF
        shuffleModeEnabled = false
    }
    private fun controlled(delegate: Player): Player = object : ForwardingPlayer(delegate) {
        override fun play() = runtime.resume()
        override fun pause() = runtime.pause()
        override fun stop() = runtime.stop()
        override fun setPlayWhenReady(playWhenReady: Boolean) { if (playWhenReady) runtime.resume() else runtime.pause() }
        override fun seekTo(positionMs: Long) = runtime.seek(positionMs)
        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            runtime.state.value.indexes.getOrNull(mediaItemIndex)?.let { runtime.selectParagraph(it); runtime.seek(positionMs) }
        }
        override fun seekToDefaultPosition() = runtime.seek(0)
        override fun seekToDefaultPosition(mediaItemIndex: Int) = seekTo(mediaItemIndex, 0)
        override fun seekBack() = runtime.seek(delegate.currentPosition - delegate.seekBackIncrement)
        override fun seekForward() = runtime.seek(delegate.currentPosition + delegate.seekForwardIncrement)
        override fun seekToNext() = runtime.adjacent(1)
        override fun seekToNextMediaItem() = runtime.adjacent(1)
        override fun seekToPrevious() = runtime.adjacent(-1)
        override fun seekToPreviousMediaItem() = runtime.adjacent(-1)
        override fun setPlaybackSpeed(speed: Float) = runtime.setSpeed(speed)
        override fun setPlaybackParameters(playbackParameters: PlaybackParameters) = runtime.setSpeed(playbackParameters.speed)
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS).remove(Player.COMMAND_SET_MEDIA_ITEM)
            .remove(Player.COMMAND_SET_REPEAT_MODE).remove(Player.COMMAND_SET_SHUFFLE_MODE).build()
    }
    internal fun resetPlayer() {
        player.release()
        player = buildPlayer()
        session?.setPlayer(controlled(player))
        runtime.attach(this, player)
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        if (controllerInfo.uid == Process.myUid() || controllerInfo.uid == Process.SYSTEM_UID || controllerInfo.isTrusted) session else null
    override fun onTaskRemoved(rootIntent: Intent?) { if (!player.playWhenReady) stopSelf() }
    override fun onDestroy() {
        session?.release(); session = null
        player.release()
        runtime.detached(this)
        super.onDestroy()
    }
}
