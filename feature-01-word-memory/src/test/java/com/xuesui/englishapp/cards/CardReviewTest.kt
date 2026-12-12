package com.xuesui.englishapp.cards

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class CardReviewTest {
    private val first = WordCard("1", "ship", "船")
    private val second = WordCard("2", "harbour", "港口")
    private val old = first.copy(word = "boat")
    private val polysemy = first.copy(chinese = "运送")
    private val books = listOf(CardSource("a", "甲", listOf(first, second)),
        CardSource("b", "乙", listOf(old, first, polysemy)), CardSource("c", "选词", listOf(second, first)))
    private val day = LocalDate.of(2028, 2, 28)

    @Test fun allArticleAndManualChoicesKeepStableOrderAndDistinctIdentity() {
        val all = reviewCandidates(books, null, ReviewFilter.ALL, emptyMap(), day)
        assertEquals(listOf(first, second, old, polysemy), all)
        assertEquals(listOf(old, first, polysemy), reviewCandidates(books, "b", ReviewFilter.ALL, emptyMap(), day))
        val selected = setOf(polysemy.identity, first.identity)
        assertEquals(listOf(first, polysemy), all.filter { it.identity in selected })
        assertNotEquals(WordCard("1","23","4").identity, WordCard("12","3","4").identity)
    }

    @Test fun sequentialAndShuffledOrdersRetainAllCardsExactlyOnce() {
        val cards = (1..20).map { first.copy(id = it.toString()) }
        assertEquals(cards, reviewOrder(cards, false))
        val shuffled = reviewOrder(cards, true, Random(42))
        assertNotEquals(cards, shuffled)
        assertEquals(cards.toSet(), shuffled.toSet())
        assertEquals(cards.size, shuffled.size)
    }

    @Test fun knownAdvancesOneStageAtATimeAndUsesConfiguredCalendarDays() {
        val intervals = listOf(2, 3, 5, 8, 16, 31)
        var prior: CardProgress? = null
        for (stage in listOf(1,2,3,4,5,6,6)) {
            prior = rateCard(first, prior, Rating.KNOWN, day, intervals)
            assertEquals(stage, prior.stage)
            assertEquals(day.plusDays(intervals[stage - 1].toLong()).toEpochDay(), prior.dueDay)
        }
        assertFalse(validIntervals(listOf(1,2,2,7,15,30)))
        assertFalse(validIntervals(listOf(0,2,4,7,15,30)))
        assertFalse(validIntervals(listOf(1,2,4)))
    }

    @Test fun uncertainKeepsStageForgottenResetsAndMissesNeverLeakToLegacyHomonyms() {
        val prior = CardProgress(first.identity, 5, day.toEpochDay(), 0)
        val uncertain = rateCard(first, prior, Rating.UNCERTAIN, day, defaultIntervals)
        assertEquals(5, uncertain.stage)
        assertEquals(day.plusDays(1).toEpochDay(), uncertain.dueDay)
        assertEquals(0, rateCard(first, null, Rating.UNCERTAIN, day, defaultIntervals).stage)
        val forgotten = rateCard(first, uncertain, Rating.FORGOTTEN, day, defaultIntervals)
        assertEquals(1, forgotten.stage)
        assertEquals(1, forgotten.mistakes)
        val progress = mapOf(first.identity to forgotten)
        assertEquals(listOf(first), reviewCandidates(books, null, ReviewFilter.MISSED, progress, day))
        assertEquals(listOf(second, old, polysemy), reviewCandidates(books, null, ReviewFilter.NEW, progress, day))
        assertTrue(reviewCandidates(books, null, ReviewFilter.DUE, progress, day).isEmpty())
        assertEquals(listOf(first), reviewCandidates(books, null, ReviewFilter.DUE, progress, LocalDate.of(2028,2,29)))
        assertEquals(listOf(first), reviewCandidates(books, null, ReviewFilter.DUE, progress, day.plusDays(3)))
    }

    @Test fun daylightSavingChangeStillUsesNextLocalDate() {
        val late = ZonedDateTime.of(2026,3,7,23,30,0,0,ZoneId.of("America/New_York"))
        val score = rateCard(first, null, Rating.KNOWN, late.toLocalDate(), defaultIntervals)
        assertEquals(LocalDate.of(2026,3,8), LocalDate.ofEpochDay(score.dueDay))
    }

    @Test fun revealHideGradeAndAdvanceRejectStaleAndDuplicateEvents() {
        val s = ReviewSession(token = "run", total = 2, chineseFirst = true)
        assertNull(s.grade("run", 0, Rating.KNOWN))
        val shown = s.flip("run", 0, true)!!
        assertNull(shown.flip("run", 0, true))
        assertEquals(s, shown.flip("run", 0, false))
        val graded = shown.grade("run", 0, Rating.FORGOTTEN)!!
        assertEquals(1, graded.completedCount)
        assertNull(graded.grade("run", 0, Rating.KNOWN))
        assertNull(graded.flip("run", 0, false))
        val next = graded.advance("run", 0)!!
        assertNull(next.advance("run", 0))
        assertNull(next.flip("other-run", 1, true))
        assertFalse(next.revealed)
        assertNull(next.rating)
        val done = next.flip("run", 1, true)!!.grade("run", 1, Rating.KNOWN)!!.advance("run", 1)!!
        assertEquals(2, done.completedCount)
        assertNull(done.flip("run", 2, true))
    }
}
