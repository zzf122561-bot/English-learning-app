package com.xuesui.englishapp.cards

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Composable
internal fun WordCardsScreen(model: CardsViewModel) {
    val state by model.session.collectAsStateWithLifecycle(initialValue = null)
    val busy by model.busy.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::importSelection)
    }
    var setup by rememberSaveable { mutableStateOf(false) }
    val current = state?.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val content = Modifier.widthIn(max = 720.dp).fillMaxSize()
        when {
            state == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            current != null && !setup -> {
                BackHandler { setup = true }
                ReviewScreen(current, busy, model::flip, model::grade, model::advance, { setup = true }, content)
            }
            else -> SetupScreen(
                session = current?.session, model = model, busy = busy,
                onImport = { picker.launch(arrayOf("*/*")) }, onReview = { setup = false }, modifier = content,
            )
        }
        if (busy) LinearProgressIndicator(Modifier.widthIn(max = 720.dp).fillMaxWidth())
    }
    message?.let {
        AlertDialog(onDismissRequest = { model.message.value = null }, text = { Text(it) },
            confirmButton = { TextButton(onClick = { model.message.value = null }) { Text("完成") } })
    }
}

@Composable
private fun today(): LocalDate {
    val owner = LocalLifecycleOwner.current
    val day by produceState(LocalDate.now(), owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = ZonedDateTime.now()
                value = now.toLocalDate()
                val midnight = value.plusDays(1).atStartOfDay(now.zone)
                delay(Duration.between(now, midnight).toMillis().coerceIn(1L, 60_000L))
            }
        }
    }
    return day
}

@Composable
private fun SetupScreen(
    session: ReviewSession?, model: CardsViewModel, busy: Boolean,
    onImport: () -> Unit, onReview: () -> Unit, modifier: Modifier,
) {
    val catalog by model.sources.collectAsStateWithLifecycle(initialValue = null)
    val intervals by model.intervals.collectAsStateWithLifecycle(initialValue = null)
    val sources = catalog ?: run {
        CircularProgressIndicator()
        return
    }
    val source by model.source.collectAsStateWithLifecycle()
    val selected by model.selected.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(ReviewFilter.ALL) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var shuffle by rememberSaveable { mutableStateOf(false) }
    var chineseFirst by rememberSaveable { mutableStateOf(false) }
    var pickSource by rememberSaveable { mutableStateOf(false) }
    var editIntervals by rememberSaveable { mutableStateOf(false) }
    var confirmStart by rememberSaveable { mutableStateOf(false) }
    val day = today()
    var filtered by remember(sources, source, filter, day) { mutableStateOf<List<WordCard>?>(null) }
    LaunchedEffect(sources, source, filter, day) {
        filtered = model.candidates(sources, source, filter, day)
    }
    val candidates = filtered.orEmpty()
    var practice by remember(candidates, manual, selected) {
        mutableStateOf(if (manual) emptyList() else candidates)
    }
    if (manual) LaunchedEffect(candidates, selected) {
        practice = withContext(Dispatchers.Default) {
            candidates.filterIndexed { index, card ->
                if (index % 64 == 0) ensureActive()
                card.identity in selected
            }
        }
    }
    var matches by remember(candidates, manual, search) { mutableStateOf(emptyList<WordCard>()) }
    if (manual) LaunchedEffect(candidates, search) {
        matches = searchCards(candidates, search)
    }
    val unfinished = session != null && session.position < session.total
    val start = { model.start(practice, shuffle, chineseFirst, session?.token, onReview) }
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("记忆卡", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
        }
        if (unfinished) item {
            FilledTonalButton(onClick = onReview) { Text("继续上次练习 · 已评 ${session.completedCount} / ${session.total}") }
        }
        item {
            Actions {
                OutlinedButton(onClick = onImport, enabled = !busy) { Text("导入 Studio 选词") }
                TextButton(onClick = { editIntervals = true }, enabled = intervals != null) { Text("复习间隔") }
            }
        }
        item {
            Text("卡片来源", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { pickSource = true }) {
                Text(if (source == null) "全部文章和选词" else sources.firstOrNull { it.key == source }?.title ?: "所选来源暂无卡片")
            }
        }
        item {
            Actions {
                ReviewFilter.entries.forEach { f ->
                    FilterChip(selected = f == filter, onClick = { filter = f }, label = { Text(f.label) })
                }
            }
        }
        item {
            Text("练习方式", style = MaterialTheme.typography.titleMedium)
            Actions {
                FilterChip(!chineseFirst, { chineseFirst = false }, { Text("看英文想中文") })
                FilterChip(chineseFirst, { chineseFirst = true }, { Text("看中文想英文") })
            }
            Actions {
                FilterChip(!shuffle, { shuffle = false }, { Text("顺序") })
                FilterChip(shuffle, { shuffle = true }, { Text("打乱") })
                FilterChip(manual, { manual = !manual }, { Text("手选卡片") })
            }
        }
        item {
            Button(onClick = { if (unfinished) confirmStart = true else start() }, enabled = !busy && practice.isNotEmpty()) {
                Text("开始练习 · ${practice.size} 张")
            }
            if (filtered == null) {
                LinearProgressIndicator()
            } else if (candidates.isEmpty()) {
                val emptyText = when {
                    sources.isEmpty() -> "导入 Studio 选词，或先在学习页导入带编号词条的文章。"
                    filter == ReviewFilter.DUE -> "当前来源今天没有到期卡片。"
                    else -> "当前来源没有符合条件的卡片。"
                }
                Text(emptyText, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (manual && candidates.isNotEmpty()) {
            item { OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("查找编号、英文或中文") }) }
            items(matches, key = { it.identity }) { card ->
                val checked = card.identity in selected
                Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = { model.toggle(card.identity) })
                    .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked, onCheckedChange = null)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("${card.id} · ${card.word}", style = MaterialTheme.typography.titleMedium)
                        Text(card.chinese)
                    }
                }
            }
        }
    }
    if (pickSource) AlertDialog(
        onDismissRequest = { pickSource = false }, title = { Text("选择卡片来源") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                item { TextButton(onClick = { model.chooseSource(null); pickSource = false }) { Text("全部文章和选词") } }
                items(sources, key = { it.key }) { item ->
                    val kind = if (item.key.startsWith("studio:")) "Studio 选词" else "文章"
                    TextButton(onClick = { model.chooseSource(item.key); pickSource = false }) {
                        Text("${item.title} · $kind · ${item.cards.size} 张")
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { pickSource = false }) { Text("关闭") } },
    )
    if (confirmStart) AlertDialog(
        onDismissRequest = { confirmStart = false }, title = { Text("开始新的练习？") },
        text = { Text("当前练习队列将被替换，已评分的复习记录会保留。") },
        confirmButton = { TextButton(onClick = { confirmStart = false; start() }, enabled = !busy && practice.isNotEmpty()) { Text("开始") } },
        dismissButton = { TextButton(onClick = { confirmStart = false }) { Text("继续设置") } },
    )
    if (editIntervals && intervals != null) IntervalDialog(checkNotNull(intervals), { editIntervals = false }) {
        model.setIntervals(it)
        editIntervals = false
    }
}

internal suspend fun searchCards(cards: List<WordCard>, query: String): List<WordCard> {
    if (query.isBlank()) return cards
    delay(200)
    return withContext(Dispatchers.Default) { matchingCards(cards, query) { ensureActive() } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

@Composable
private fun IntervalDialog(days: List<Int>, close: () -> Unit, save: (List<Int>) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(days.joinToString("，")) }
    val parts = draft.trim().split(Regex("[,，\\s]+"))
    val parsed = parts.mapNotNull(String::toIntOrNull)
    val valid = parsed.size == parts.size && validIntervals(parsed)
    AlertDialog(onDismissRequest = close, title = { Text("复习间隔") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("依次输入六个递增的天数，用逗号分隔。下次评分起生效。")
            OutlinedTextField(draft, { draft = it }, label = { Text("各阶段天数（1–3650）") }, isError = !valid)
            TextButton(onClick = { draft = defaultIntervals.joinToString("，") }) { Text("恢复默认间隔") }
        }
    }, confirmButton = { TextButton(onClick = { save(parsed) }, enabled = valid) { Text("保存") } },
        dismissButton = { TextButton(onClick = close) { Text("取消") } })
}

@Composable
internal fun ReviewScreen(
    current: CurrentCard, busy: Boolean, flip: (ReviewSession, Boolean) -> Unit,
    grade: (ReviewSession, Rating) -> Unit, advance: (ReviewSession) -> Unit, setup: () -> Unit, modifier: Modifier,
) {
    val s = current.session
    val card = current.card
    key(s.token, s.position) {
        Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (s.position >= s.total) {
                Text("本组完成", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                Text("已评分 ${s.completedCount} / ${s.total} 张")
                Button(onClick = setup) { Text("选择下一组") }
                return@Column
            }
            if (card == null) {
                Text("无法读取当前卡片。")
                TextButton(onClick = setup) { Text("返回练习设置") }
                return@Column
            }
            Text("第 ${s.position + 1} / ${s.total} 张 · 已评分 ${s.completedCount}",
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace))
            LinearProgressIndicator(progress = { s.completedCount.toFloat() / s.total }, modifier = Modifier.fillMaxWidth())
            val english = s.revealed == s.chineseFirst
            val action = if (s.revealed) "返回题面" else "显示答案"
            Surface(shape = MaterialTheme.shapes.extraLarge,
                color = if (s.revealed) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !busy && s.rating == null, role = Role.Button,
                    onClickLabel = action, onClick = { flip(s, !s.revealed) })) {
                Column(Modifier.animateContentSize().heightIn(min = 200.dp).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                    Text("${card.id} · " + if (s.revealed) "答案" else "题面", style = MaterialTheme.typography.labelLarge)
                    AnimatedContent(targetState = english, label = "卡片翻面") { isEnglish ->
                        Text(if (isEnglish) card.word else card.chinese,
                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = if (isEnglish) FontFamily.Serif else FontFamily.SansSerif))
                    }
                }
            }
            if (s.rating == null) {
                OutlinedButton(onClick = { flip(s, !s.revealed) }, enabled = !busy) { Text(action) }
                if (s.revealed) Actions {
                    Rating.entries.forEach { r ->
                        FilledTonalButton(onClick = { grade(s, r) }, enabled = !busy) { Text(r.label) }
                    }
                }
            } else {
                Text("已评为「${Rating.valueOf(s.rating).label}」")
                Button(onClick = { advance(s) }, enabled = !busy) { Text(if (s.position + 1 == s.total) "完成本组" else "下一张") }
            }
            TextButton(onClick = setup) { Text("返回练习设置") }
        }
    }
}
