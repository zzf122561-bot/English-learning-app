package com.xuesui.englishapp.media

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    val range = if (paragraphIndex == null) "全文" else "本段"
    var error by remember(documentId, paragraphIndex) { mutableStateOf<String?>(null) }
    var waiting by remember(documentId, paragraphIndex) { mutableStateOf(false) }
    LaunchedEffect(state.phase, state.message, state.documentId) {
        if (waiting && state.phase == MediaPhase.FAILED) { waiting = false; error = state.message }
        else if (waiting && state.selection != null && state.documentId == documentId && state.phase != MediaPhase.PREPARING) waiting = false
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
    var expanded by remember { mutableStateOf(false) }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable(enabled = state.selection != null) { expanded = true }, verticalArrangement = Arrangement.Center) {
                    Text(state.selection?.document?.title ?: "段落播放器", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.message, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (state.documentId != null) TextButton({ if (state.desired) runtime.pause() else runtime.resume() }) {
                    Text(if (state.desired) "暂停" else if (state.phase == MediaPhase.COMPLETED) "重播" else "继续")
                }
                TextButton({ expanded = true }, enabled = state.selection != null) { Text("展开") }
            }
            if (state.duration > 0) LinearProgressIndicator(progress = { (state.position.toFloat() / state.duration).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(2.dp))
        }
    }
    if (expanded && state.selection != null) ExpandedPlayer(runtime, state) { expanded = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpandedPlayer(runtime: MediaPlayback, state: MediaPlaybackState, dismiss: () -> Unit) {
    val selection = state.selection ?: return
    val mediaId = state.paragraph?.let { "${selection.revision}:$it" }
    var dragging by remember(mediaId) { mutableStateOf<Float?>(null) }
    var showChinese by remember { mutableStateOf(false) }
    val cursor = state.indexes.indexOf(state.paragraph)
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().widthIn(max = 720.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(dismiss) { Text("收起") }
                    Text("正在播放", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    TextButton({ runtime.stop(); dismiss() }) { Text("停止") }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item {
                        Text(selection.document.title, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Serif)
                        Text("第${(state.paragraph ?: 0) + 1}段 / 共${selection.document.paragraphs.size}段${if (state.single != null) " · 单段播放" else " · 全文播放"}", color = MaterialTheme.colorScheme.primary)
                        Text(state.message, style = MaterialTheme.typography.bodySmall)
                    }
                    item {
                        Slider(value = dragging ?: state.position.coerceIn(0, maxOf(1, state.duration)).toFloat(), onValueChange = { dragging = it },
                            onValueChangeFinished = { dragging?.let { runtime.seek(it.toLong(), mediaId) }; dragging = null },
                            valueRange = 0f..maxOf(1, state.duration).toFloat(), enabled = state.duration > 0,
                            modifier = Modifier.semantics { contentDescription = "播放进度" })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(playbackTime(dragging?.toLong() ?: state.position)); Text(playbackTime(state.duration))
                        }
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            TextButton({ runtime.adjacent(-1) }, enabled = cursor > 0) { Text("上一段") }
                            Button({ if (state.desired) runtime.pause() else runtime.resume() }) { Text(if (state.desired) "暂停播放" else if (state.phase == MediaPhase.COMPLETED) "重播" else "继续播放") }
                            TextButton({ runtime.adjacent(1) }, enabled = cursor >= 0 && cursor < state.indexes.lastIndex) { Text("下一段") }
                        }
                    }
                    item {
                        Text("播放速度 · ${state.speed}×", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { speed ->
                                FilterChip(selected = speed == state.speed, onClick = { runtime.setSpeed(speed) }, label = { Text("${speed}×") })
                            }
                        }
                    }
                    item {
                        HorizontalDivider()
                        selection.document.paragraphs.getOrNull(state.paragraph ?: -1)?.let { paragraph ->
                            Text(buildAnnotatedString {
                                append(paragraph.english)
                                paragraph.targets.forEach { target -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), target.englishStart, target.englishEnd) }
                            }, style = MaterialTheme.typography.bodyLarge)
                            TextButton({ showChinese = !showChinese }) { Text(if (showChinese) "隐藏译文" else "显示译文") }
                            if (showChinese) Text(paragraph.chinese, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item { Text("自然段片段", style = MaterialTheme.typography.titleMedium) }
                    items(state.indexes, key = { it }) { index ->
                        Surface(shape = MaterialTheme.shapes.medium, color = if (index == state.paragraph) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface) {
                            Column(Modifier.fillMaxWidth().clickable { runtime.selectParagraph(index) }.padding(16.dp)) {
                                Text("第${index + 1}段${if (index == state.paragraph) " · 当前" else ""}", color = MaterialTheme.colorScheme.primary)
                                Text(selection.document.paragraphs[index].english, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun playbackTime(millis: Long): String = String.format(Locale.ROOT, "%d:%02d", millis.coerceAtLeast(0) / 60_000, millis.coerceAtLeast(0) / 1000 % 60)
