package com.xuesui.englishapp.cards

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xuesui.englishapp.data.WordMemoryDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class CardsState(
    val sources: List<CardSource>,
    val progress: Map<String, CardProgress>,
    val intervals: List<Int>,
    val current: CurrentCard?,
)

internal class CardsViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = CardRepository(CardDatabase.get(application), WordMemoryDatabase.getInstance(application).articleCardDao())
    val state = combine(repo.sources, repo.progress, repo.intervals, repo.current, ::CardsState)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val source = MutableStateFlow<String?>(null)
    // Manual selections can exceed Android's saved-instance Bundle limit.
    val selected = MutableStateFlow<Set<String>>(emptySet())

    fun chooseSource(key: String?) {
        source.value = key
        selected.value = emptySet()
    }

    fun toggle(key: String) {
        val prior = selected.value
        selected.value = if (key in prior) prior - key else prior + key
    }

    fun importSelection(uri: Uri) = runAction {
        val resolver = getApplication<Application>().contentResolver
        val (key, count) = withContext(Dispatchers.IO) {
            val cards = resolver.openInputStream(uri)?.use(SelectionImport::read) ?: error("无法打开选词文件")
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }?.substringAfterLast('/')?.removeSuffix(".selection.json")?.take(160)
                ?.takeIf(String::isNotBlank) ?: "Studio 选词"
            repo.importDeck(cards, name) to cards.size
        }
        chooseSource(key)
        message.value = "选词已就绪，共 ${count} 张。"
    }

    fun start(cards: List<WordCard>, shuffle: Boolean, chineseFirst: Boolean, expected: String?, done: () -> Unit) =
        runAction {
            withContext(Dispatchers.Default) { repo.start(reviewOrder(cards, shuffle), chineseFirst, expected) }
            done()
        }

    fun flip(session: ReviewSession, show: Boolean) = runAction { repo.flip(session, show) }
    fun grade(session: ReviewSession, rating: Rating) = runAction { repo.grade(session, rating) }
    fun advance(session: ReviewSession) = runAction { repo.advance(session) }
    fun setIntervals(days: List<Int>) = runAction { repo.setIntervals(days) }

    private fun runAction(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                message.value = "操作未完成。 " + (e.localizedMessage?.take(180) ?: "请检查文件或本机存储后重试。")
            } finally {
                busy.value = false
            }
        }
    }
}
