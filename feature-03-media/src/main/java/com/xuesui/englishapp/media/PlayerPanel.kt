package com.xuesui.englishapp.media

import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xuesui.englishapp.contracts.StudyParagraph
import kotlinx.coroutines.launch

@Composable
internal fun PlayerPanel(
    state: MediaPlaybackState,
    progress: State<PlaybackProgress>,
    onToggle: () -> Unit,
    onAdjacent: (Int) -> Unit,
    onSeek: (Long, String?) -> Unit,
    onSpeed: (Float) -> Unit,
    onSelect: (Int) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selection = state.selection ?: return
    val document = selection.document
    var expanded by rememberSaveable(selection.documentId) { mutableStateOf(false) }
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = expanded
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "展开播放器") { expanded = true }
                        .heightIn(min = 60.dp).padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RecordCover(36.dp, 0f)
                    Column(Modifier.weight(1f)) {
                        Text(document.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(state.segmentStatus(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ExpandLess, null, Modifier.size(20.dp))
                }
                PlayControl(state, onToggle, large = false)
            }
            MiniProgress(progress)
        }
    }

    if (expanded || visibility.currentState || !visibility.isIdle) {
        var queueOpen by rememberSaveable { mutableStateOf(false) }
        val back = { if (queueOpen) queueOpen = false else expanded = false }
        Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            AnimatedVisibility(visibleState = visibility, enter = fadeIn(tween(180)) + slideInVertically { it / 12 },
                exit = fadeOut(tween(120)) + slideOutVertically { it / 16 }) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                        Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = back) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, if (queueOpen) "返回播放器" else "收起播放器")
                                }
                                Text(if (queueOpen) "播放队列" else "听读", Modifier.weight(1f).semantics { heading() },
                                    style = MaterialTheme.typography.titleMedium)
                                if (!queueOpen) IconButton(onClick = { queueOpen = true }) {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, "打开播放队列")
                                }
                                IconButton(onClick = onStop) { Icon(Icons.Rounded.Stop, "停止播放") }
                            }
                            if (queueOpen) {
                                ParagraphQueue(state, onSelect = { index -> onSelect(index); queueOpen = false })
                            } else {
                                PlayerContent(state, progress, onToggle, onAdjacent, onSeek, onSpeed, onQueue = { queueOpen = true })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniProgress(progress: State<PlaybackProgress>) {
    val duration by remember(progress) { derivedStateOf { progress.value.duration } }
    if (duration > 0) LinearProgressIndicator(
        progress = {
            val value = progress.value
            value.position.coerceIn(0, value.duration).toFloat() / value.duration.coerceAtLeast(1)
        },
        modifier = Modifier.fillMaxWidth().height(3.dp),
    )
}

private fun MediaPlaybackState.segmentStatus(): String {
    val status = when (phase) {
        MediaPhase.PREPARING -> "准备播放"
        MediaPhase.PLAYING -> "正在播放"
        MediaPhase.PAUSED -> "已暂停"
        MediaPhase.COMPLETED -> "播放完毕"
        MediaPhase.FAILED -> message
        MediaPhase.IDLE -> ""
    }
    return listOfNotNull(paragraph?.let { "第${it + 1}段" }, status).joinToString(" · ")
}

@Composable
private fun PlayControl(state: MediaPlaybackState, onClick: () -> Unit, large: Boolean) {
    val label = when {
        state.desired -> "暂停播放"
        state.phase == MediaPhase.COMPLETED -> "重播"
        state.phase == MediaPhase.FAILED -> "重试播放"
        else -> "继续播放"
    }
    val icon = when {
        state.desired -> Icons.Rounded.Pause
        state.phase == MediaPhase.COMPLETED -> Icons.Rounded.Replay
        else -> Icons.Rounded.PlayArrow
    }
    FilledIconButton(onClick, modifier = Modifier.size(if (large) 64.dp else 48.dp).semantics { contentDescription = label }) {
        Crossfade(targetState = icon, label = "播放键") {
            Icon(it, null, Modifier.size(if (large) 32.dp else 24.dp))
        }
    }
}

@Composable
private fun RecordCover(size: Dp, rotation: Float) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2
        drawCircle(Brush.linearGradient(listOf(colors.primary, colors.tertiary)), radius = r)
        rotate(rotation) {
            for (i in 4..9) {
                drawCircle(colors.onPrimary.copy(alpha = .24f), radius = r * i / 10, style = Stroke(r * .008f))
            }
            drawArc(colors.onPrimary.copy(alpha = .36f), 200f, 44f, useCenter = false,
                topLeft = Offset(r * .18f, r * .18f), size = this.size * .82f, style = Stroke(r * .035f))
        }
        drawCircle(colors.primaryContainer, radius = r * .30f)
        drawCircle(colors.onPrimaryContainer, radius = r * .055f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerContent(
    state: MediaPlaybackState, progress: State<PlaybackProgress>, onToggle: () -> Unit, onAdjacent: (Int) -> Unit,
    onSeek: (Long, String?) -> Unit, onSpeed: (Float) -> Unit, onQueue: () -> Unit,
) {
    val document = state.selection!!.document
    val cursor = state.indexes.indexOf(state.paragraph)
    var showChinese by rememberSaveable { mutableStateOf(false) }
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item {
            // The groove follows actual played time. Pausing holds it still; seeking moves it.
            val angle = if (motionScale?.scaleFactor == 0f) 0f else (progress.value.position % 24000L) * .015f
            RecordCover(124.dp, angle)
        }
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(document.title, Modifier.semantics { heading() }, fontFamily = FontFamily.Serif, style = MaterialTheme.typography.headlineSmall)
                AnimatedContent(state.segmentStatus(), label = "段落状态") { status ->
                    Text(status, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item { key(progress.value.seekableMediaId) { PlaybackTimeline(progress.value, onSeek) } }
        item {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                IconButton({ onAdjacent(-1) }, enabled = cursor > 0, modifier = Modifier.size(64.dp)) { Icon(Icons.Rounded.SkipPrevious, "上一段") }
                PlayControl(state, onToggle, large = true)
                IconButton({ onAdjacent(1) }, enabled = cursor in 0 until state.indexes.lastIndex, modifier = Modifier.size(64.dp)) { Icon(Icons.Rounded.SkipNext, "下一段") }
            }
        }
        item {
            Column(Modifier.fillMaxWidth()) {
                Text("播放速度", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { speed ->
                        FilterChip(state.speed == speed, { onSpeed(speed) }, label = { Text("${speed}×") })
                    }
                }
            }
        }
        item {
            document.paragraphs.getOrNull(state.paragraph ?: -1)?.let {
                Transcript(it, showChinese, toggle = { showChinese = !showChinese })
            }
        }
        item { OutlinedButton(onQueue) { Text("播放队列（${state.indexes.size}段）") } }
    }
}

@Composable
private fun PlaybackTimeline(state: PlaybackProgress, onSeek: (Long, String?) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = state.duration.coerceAtLeast(0)
    val shown = dragging?.toLong() ?: state.position
    val times = playbackTime(shown) + " / " + if (duration > 0) playbackTime(duration) else "—"
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = (dragging ?: state.position.toFloat()).coerceIn(0f, duration.toFloat()),
            valueRange = 0f..maxOf(1L, duration).toFloat(),
            enabled = state.seekableMediaId != null,
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { onSeek(it.toLong(), state.seekableMediaId) }; dragging = null },
            modifier = Modifier.semantics { contentDescription = "本段播放进度"; stateDescription = times },
        )
        Text(times, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun Transcript(paragraph: StudyParagraph, showChinese: Boolean, toggle: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            AnimatedContent(paragraph, label = "当前英文段") { active ->
                Text(remember(active) {
                    buildAnnotatedString {
                        append(active.english)
                        active.targets.forEach { addStyle(SpanStyle(fontWeight = FontWeight.Bold), it.englishStart, it.englishEnd) }
                    }
                }, style = MaterialTheme.typography.bodyLarge)
            }
            TextButton(toggle) { Text(if (showChinese) "隐藏译文" else "显示译文") }
            AnimatedVisibility(showChinese) { Text(paragraph.chinese, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun ParagraphQueue(state: MediaPlaybackState, onSelect: (Int) -> Unit) {
    val document = state.selection!!.document
    val current = state.indexes.indexOf(state.paragraph)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = current.coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    TextButton(onClick = { scope.launch { list.scrollToItem(current) } }, enabled = current >= 0) {
        Text("定位当前段")
    }
    LazyColumn(state = list, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(state.indexes, key = { _, index -> index }) { _, index ->
            val selected = state.paragraph == index
            val colors = MaterialTheme.colorScheme
            Surface(shape = MaterialTheme.shapes.medium, color = if (selected) colors.secondaryContainer else colors.surface) {
                Column(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = { onSelect(index) }).padding(14.dp)) {
                    Text("第${index + 1}段", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelLarge)
                    Text(document.paragraphs[index].english, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
