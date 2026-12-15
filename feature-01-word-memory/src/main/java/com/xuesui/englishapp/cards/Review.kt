package com.xuesui.englishapp.cards

import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.PrimaryKey
import java.time.LocalDate
import kotlin.random.Random

internal data class WordCard(val id: String, val word: String, val chinese: String) {
    // Lengths distinguish opaque IDs and texts even when they contain separators.
    @field:Ignore val identity: String = "${id.length}:$id${word.length}:$word$chinese"
}

internal enum class Rating(val label: String) { KNOWN("记住"), UNCERTAIN("模糊"), FORGOTTEN("忘记") }
internal enum class ReviewFilter(val label: String) { ALL("全部"), DUE("今日到期"), NEW("未学习"), MISSED("易错") }

internal val defaultIntervals = listOf(1, 2, 4, 7, 15, 30)

internal fun validIntervals(days: List<Int>): Boolean =
    days.size == defaultIntervals.size && days.all { it in 1..3650 } && days.zipWithNext().all { (a, b) -> a < b }

@Entity(tableName = "progress")
internal data class CardProgress(
    @PrimaryKey val identity: String,
    val stage: Int,
    val dueDay: Long,
    val mistakes: Int,
)

internal fun rateCard(
    card: WordCard, previous: CardProgress?, rating: Rating, today: LocalDate, intervals: List<Int>,
): CardProgress {
    require(validIntervals(intervals))
    val priorStage = previous?.stage ?: 0
    val stage = when (rating) {
        Rating.KNOWN -> (priorStage + 1).coerceAtMost(intervals.size)
        Rating.UNCERTAIN -> priorStage
        Rating.FORGOTTEN -> 1
    }
    val delay = if (rating == Rating.KNOWN) intervals[stage - 1] else 1
    return CardProgress(card.identity, stage, today.plusDays(delay.toLong()).toEpochDay(),
        (previous?.mistakes ?: 0) + if (rating == Rating.FORGOTTEN) 1 else 0)
}

internal data class CardSource(val key: String, val title: String, val cards: List<WordCard>)

internal fun reviewCandidates(
    sources: List<CardSource>, sourceKey: String?, filter: ReviewFilter,
    progress: Map<String, CardProgress>, today: LocalDate,
    checkActive: () -> Unit = {},
): List<WordCard> {
    val seen = HashSet<String>()
    val candidates = ArrayList<WordCard>()
    val day = today.toEpochDay()
    for (source in sources) {
        if (sourceKey != null && source.key != sourceKey) continue
        source.cards.forEachIndexed { index, card ->
            if (index % 64 == 0) checkActive()
            if (!seen.add(card.identity)) return@forEachIndexed
            val prior = progress[card.identity]
            val include = when (filter) {
                ReviewFilter.ALL -> true
                ReviewFilter.DUE -> prior != null && prior.dueDay <= day
                ReviewFilter.NEW -> prior == null
                ReviewFilter.MISSED -> prior != null && prior.mistakes > 0
            }
            if (include) candidates.add(card)
        }
    }
    return candidates
}

internal fun matchingCards(cards: List<WordCard>, query: String, checkActive: () -> Unit): List<WordCard> {
    if (query.isBlank()) return cards
    return cards.filterIndexed { index, card ->
        if (index % 64 == 0) checkActive()
        card.id.contains(query, true) || card.word.contains(query, true) || card.chinese.contains(query)
    }
}

internal fun reviewOrder(candidates: List<WordCard>, shuffle: Boolean, random: Random = Random.Default) =
    if (shuffle) candidates.shuffled(random) else candidates

@Entity(tableName = "review_session")
internal data class ReviewSession(
    @PrimaryKey val slot: Int = 1,
    val token: String,
    val total: Int,
    val chineseFirst: Boolean,
    val position: Int = 0,
    val revealed: Boolean = false,
    val rating: String? = null,
) {
    val completedCount get() = position + if (rating != null) 1 else 0

    private fun matches(expectedToken: String, index: Int) =
        token == expectedToken && position == index && position < total

    fun flip(expectedToken: String, index: Int, show: Boolean): ReviewSession? =
        if (matches(expectedToken, index) && rating == null && revealed != show) copy(revealed = show) else null

    fun grade(expectedToken: String, index: Int, value: Rating): ReviewSession? =
        if (matches(expectedToken, index) && revealed && rating == null) copy(rating = value.name) else null

    fun advance(expectedToken: String, index: Int): ReviewSession? =
        if (matches(expectedToken, index) && rating != null) copy(position = position + 1, revealed = false, rating = null) else null
}
