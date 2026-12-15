package com.xuesui.englishapp.media

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.xuesui.englishapp.contracts.StudyDocumentGateway
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class MediaPhase { IDLE, PREPARING, PLAYING, PAUSED, COMPLETED, FAILED }
internal data class MediaPlaybackState(
    val phase: MediaPhase = MediaPhase.IDLE, val documentId: String? = null,
    val paragraph: Int? = null, val single: Int? = null, val indexes: List<Int> = emptyList(),
    val desired: Boolean = false,
    val speed: Float = 1f, val selection: AudioSelection? = null, val message: String = "选择本段或全文开始播放",
    val recovering: Boolean = false,
)
internal data class PlaybackProgress(val position: Long = 0, val duration: Long = 0, val seekableMediaId: String? = null)

internal class MediaRegistry private constructor(context: Context) {
    val store = androidMediaStore(context)
    val playback = MediaPlayback(context.applicationContext, store)
    companion object {
        @Volatile private var instance: MediaRegistry? = null
        fun get(context: Context): MediaRegistry = instance ?: synchronized(this) { instance ?: MediaRegistry(context.applicationContext).also { instance = it } }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal class MediaPlayback(private val app: Context, private val store: MediaStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private val mutable = MutableStateFlow(MediaPlaybackState())
    val state = mutable.asStateFlow()
    private val timing = MutableStateFlow(PlaybackProgress())
    val progress = timing.asStateFlow()
    private val fence = SelectionFence()
    private var service: StudyMediaService? = null
    private var player: ExoPlayer? = null
    private var lease: AudioLease? = null
    private var queue: PlaybackQueue? = null
    private var documents: StudyDocumentGateway? = null
    private var recovery: Job? = null
    private var request: Pair<String, Int?>? = null
    private var speed = 1f
    private var acquisition: Job? = null
    private var lookAhead: Job? = null
    private var nextIndex: Int? = null
    private val tick = object : Runnable {
        override fun run() {
            val output = player ?: return
            if (lease == null || !output.isPlaying) return
            updateProgress(output)
            main.postDelayed(this, 500)
        }
    }
    internal fun hasPendingProgressTick(): Boolean = main.hasCallbacks(tick)

    fun recover(gateway: StudyDocumentGateway) {
        documents = gateway
        if (recovery?.isActive == true) return
        recovery = scope.launch {
            mutable.value = mutable.value.copy(recovering = true)
            try { store.recover(gateway) }
            catch (cancel: CancellationException) { throw cancel }
            catch (failure: Exception) { mutable.value = mutable.value.copy(message = "学习包恢复未完成：${failure.message}") }
            finally { mutable.value = mutable.value.copy(recovering = false) }
        }
    }

    fun play(documentId: String, paragraphIndex: Int?, gateway: StudyDocumentGateway) {
        checkMain(); val ticket = fence.next()
        acquisition?.cancel()
        queue?.pause(); player?.pause(); resetOutput(); queue = null
        request = documentId to paragraphIndex; documents = gateway
        mutable.value = MediaPlaybackState(phase = MediaPhase.PREPARING, documentId = documentId, single = paragraphIndex,
            desired = true, speed = speed, message = "正在校验音频")
        acquisition = scope.launch {
            var acquired: AudioLease? = null
            try {
                acquired = store.acquire(documentId, gateway)
                if (!fence.accepts(ticket)) return@launch
                val selection = acquired.selection
                require(paragraphIndex == null || paragraphIndex in selection.files.indices) { "自然段索引无效" }
                lease = acquired; acquired = null
                queue = PlaybackQueue(if (paragraphIndex == null) selection.files.indices.toList() else listOf(paragraphIndex))
                mutable.value = MediaPlaybackState(MediaPhase.PREPARING, documentId, queue!!.paragraph, paragraphIndex,
                    queue!!.indexes, true, speed = speed, selection = selection, message = "准备播放")
                try {
                    app.startService(Intent(app, StudyMediaService::class.java))
                    if (service != null) prepare()
                } catch (failure: RuntimeException) { fail("系统未允许播放服务启动：${failure.message}") }
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: Exception) { if (fence.accepts(ticket)) fail(failure.message ?: MediaStore.MISSING_AUDIO) }
            finally { acquired?.close() }
        }
    }

    internal fun attach(host: StudyMediaService, output: ExoPlayer) {
        service = host; player = output
        output.setPlaybackSpeed(speed)
        output.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (this@MediaPlayback.player !== output || lease == null || queue == null) return
                val q = queue!!
                if (output.mediaItemCount > 0 && output.currentMediaItemIndex in q.indexes.indices && !q.completed)
                    q.select(q.indexes[output.currentMediaItemIndex])
                if (output.playbackState == Player.STATE_ENDED) {
                    while (!q.completed) q.ended()
                    // Keep underlying transport intent stopped too: seeking an ended item must
                    // not restart audio merely because ExoPlayer retained playWhenReady=true.
                    if (output.playWhenReady) output.pause()
                    publish(MediaPhase.COMPLETED, "播放完毕 · 可重播")
                } else if (output.playerError == null) {
                    publish(when { !q.desired -> MediaPhase.PAUSED; output.isPlaying -> MediaPhase.PLAYING; else -> MediaPhase.PREPARING })
                }
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (this@MediaPlayback.player !== output) return
                // Focus/noisy and controller pause must never become a delayed automatic play.
                if (!playWhenReady && queue?.completed != true && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    queue?.pause(); publish(MediaPhase.PAUSED)
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                if (player === output) fail("播放失败：${error.cause?.message ?: error.message}")
            }
            override fun onPlaybackParametersChanged(parameters: PlaybackParameters) { if (player === output) { speed = parameters.speed; mutable.value = mutable.value.copy(speed = speed) } }
        })
        prepare()
    }

    private fun prepare() {
        val output = player ?: return; val active = lease ?: return; val q = queue ?: return
        val selection = active.selection
        if (output.mediaItemCount != 0) return
        val items = q.indexes.map { index ->
            val item = MediaItem.Builder().setMediaId("${selection.revision}:$index").setUri(android.net.Uri.fromFile(selection.files[index]))
                .setMediaMetadata(MediaMetadata.Builder().setTitle("${selection.document.title} · 第${index + 1}段")
                    .setArtist("saber · 学习包").setIsPlayable(true).build()).build()
            active.mediaSource(index, item)
        }
        output.setMediaSources(items, q.cursor, 0)
        output.prepare(); output.playWhenReady = q.desired
    }

    fun pause() {
        checkMain(); fence.next(); acquisition?.cancel(); queue?.pause(); player?.pause()
        if (request != null && queue?.completed != true) publish(MediaPhase.PAUSED, "已暂停 · 可继续")
    }
    fun resume() {
        checkMain(); fence.next()
        val q = queue
        if (q == null || lease == null) { request?.let { selected -> documents?.let { play(selected.first, selected.second, it) } }; return }
        val wasComplete = q.completed; q.resume()
        if (player == null) {
            try {
                app.startService(Intent(app, StudyMediaService::class.java))
            } catch (failure: RuntimeException) {
                fail("无法继续播放：${failure.message}")
                return
            }
        } else {
            if (wasComplete) player?.seekTo(0, 0)
            prepare(); player?.play()
        }
        publish(if (player?.isPlaying == true) MediaPhase.PLAYING else MediaPhase.PREPARING)
    }
    fun seek(position: Long, expectedId: String? = player?.currentMediaItem?.mediaId) {
        val output = player ?: return
        if (!output.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) return
        seekForCurrentItem(expectedId, output.currentMediaItem?.mediaId, position, output.duration)?.let {
            queue?.let { q -> if (q.completed) { output.pause(); q.select(q.paragraph, play = false) } }
            output.seekTo(it)
            updateProgress(output)
        }
    }
    fun selectParagraph(index: Int) {
        val q = queue ?: return
        if (index !in q.indexes) return
        val play = q.desired
        if (!play) player?.pause()
        if (!q.select(index, play)) return
        fence.next(); player?.seekTo(q.cursor, 0); if (q.desired) player?.play()
        publish(when {
            !q.desired -> MediaPhase.PAUSED
            player?.isPlaying == true -> MediaPhase.PLAYING
            else -> MediaPhase.PREPARING
        })
    }
    fun adjacent(direction: Int) { queue?.adjacent(direction)?.let(::selectParagraph) }
    fun setSpeed(value: Float) {
        if (!value.isFinite() || value !in 0.5f..2f) return
        speed = value; player?.setPlaybackSpeed(value); mutable.value = mutable.value.copy(speed = value)
    }
    fun stop() {
        checkMain(); fence.next(); acquisition?.cancel(); queue?.pause(); request = null; queue = null
        resetOutput(); mutable.value = MediaPlaybackState(speed = speed)
    }
    private fun resetOutput() {
        cancelRefresh()
        // ExoPlayer.release() synchronously fences decoder/file use before closing the revision lease.
        val old = lease; lease = null
        if (old != null) {
            try { service?.resetPlayer() } finally { old.close() }
        }
    }
    private fun fail(message: String) {
        fence.next(); queue?.pause(); resetOutput(); queue = null
        mutable.value = mutable.value.copy(
            phase = MediaPhase.FAILED, desired = false, message = message,
        )
    }
    private fun publish(phase: MediaPhase, message: String? = null) {
        val q = queue
        mutable.value = mutable.value.copy(phase = phase, paragraph = q?.paragraph, desired = q?.desired == true,
            speed = speed,
            message = message ?: when (phase) {
                MediaPhase.PAUSED -> "播放已暂停"; MediaPhase.COMPLETED -> "播放完毕 · 可重播"
                else -> "第${(q?.paragraph ?: 0) + 1}段 · ${speed}×"
            })
        val output = player?.takeIf { lease != null }
        main.removeCallbacks(tick)
        if (output != null) updateProgress(output)
        if (phase == MediaPhase.PLAYING && output?.isPlaying == true) main.postDelayed(tick, 500)
        val next = q?.takeIf { phase == MediaPhase.PLAYING && it.desired }?.adjacent(1)
        if (next != nextIndex) {
            lookAhead?.cancel()
            nextIndex = next
            val active = lease
            if (next != null && active != null) lookAhead = scope.launch(Dispatchers.IO) {
                try { active.prepareNext(next) { ensureActive() } }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { /* A bad future item must not interrupt this one. Verify on open. */ }
            }
        }
    }
    private fun cancelRefresh() {
        main.removeCallbacks(tick)
        lookAhead?.cancel()
        lookAhead = null
        nextIndex = null
        timing.value = PlaybackProgress()
    }
    private fun updateProgress(output: Player) {
        val duration = output.duration.coerceAtLeast(0)
        timing.value = PlaybackProgress(
            position = output.currentPosition.coerceAtLeast(0),
            duration = duration,
            seekableMediaId = output.currentMediaItem?.mediaId?.takeIf {
                duration > 0 && output.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            },
        )
    }
    internal fun detached(host: StudyMediaService) {
        if (service !== host) return
        fence.next(); acquisition?.cancel(); cancelRefresh(); service = null; player = null
        queue?.pause(); lease?.close(); lease = null
        if (request != null) publish(MediaPhase.PAUSED, "播放服务已停止；请手动继续")
    }
    private fun checkMain() { check(Looper.myLooper() == Looper.getMainLooper()) }
}
