package com.xuesui.englishapp.media

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xuesui.englishapp.contracts.StudyDocumentGateway
import java.util.Locale

/** Host composes this once; entering/leaving any screen never starts, pauses or releases playback. */
@Composable
fun MediaRuntimeHost(documents: StudyDocumentGateway) {
    val runtime = MediaRegistry.get(LocalContext.current).playback
    LaunchedEffect(runtime, documents) { runtime.recover(documents) }
}

@Composable
fun MediaPlayButton(documentId: String, paragraphIndex: Int?, documents: StudyDocumentGateway, modifier: Modifier = Modifier) {
    val runtime = MediaRegistry.get(LocalContext.current).playback
    val state by runtime.state.collectAsStateWithLifecycle()
    val selected = state.documentId == documentId && state.single == paragraphIndex && state.phase !in setOf(MediaPhase.IDLE, MediaPhase.COMPLETED, MediaPhase.FAILED)
    val matches = state.documentId == documentId && state.single == paragraphIndex
    val range = if (paragraphIndex == null) "全文" else "本段"
    var error by remember(documentId, paragraphIndex) { mutableStateOf<String?>(null) }
    var waiting by remember(documentId, paragraphIndex) { mutableStateOf(false) }
    LaunchedEffect(waiting, matches, state.phase, state.message) {
        if (!waiting) return@LaunchedEffect
        if (matches && state.phase == MediaPhase.FAILED) error = state.message
        if (!matches || state.phase != MediaPhase.PREPARING) waiting = false
    }
    TextButton(onClick = {
        if (selected) { if (state.desired || state.phase == MediaPhase.PREPARING) runtime.pause() else runtime.resume() }
        else { waiting = true; runtime.play(documentId, paragraphIndex, documents) }
    }, modifier = modifier.heightIn(min = 48.dp)) {
        Text(when { selected && state.desired -> "暂停$range"; selected && state.phase == MediaPhase.PAUSED -> "继续$range"; else -> "播放$range" })
    }
    error?.let { message -> AlertDialog(onDismissRequest = { error = null }, title = { Text("暂时无法播放") },
        text = { Text(message) }, confirmButton = { TextButton({ error = null }) { Text("知道了") } }) }
}

@Composable
fun MediaMiniPlayer(modifier: Modifier = Modifier) {
    val runtime = MediaRegistry.get(LocalContext.current).playback
    val state by runtime.state.collectAsStateWithLifecycle()
    PlayerPanel(
        state = state,
        progress = runtime.progress.collectAsStateWithLifecycle(),
        onToggle = { if (runtime.state.value.desired) runtime.pause() else runtime.resume() },
        onAdjacent = runtime::adjacent,
        onSeek = runtime::seek,
        onSpeed = runtime::setSpeed,
        onSelect = runtime::selectParagraph,
        onStop = runtime::stop,
        modifier = modifier,
    )
}

internal fun playbackTime(millis: Long): String = String.format(Locale.ROOT, "%d:%02d", millis.coerceAtLeast(0) / 60_000, millis.coerceAtLeast(0) / 1000 % 60)
