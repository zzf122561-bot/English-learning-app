package com.xuesui.englishapp.cards

import com.xuesui.englishapp.data.StudySegmentEntity
import com.xuesui.englishapp.data.StudySegmentWithTargets
import com.xuesui.englishapp.data.TargetEntity
import com.xuesui.englishapp.study.ReadingParagraphPreparation
import com.xuesui.englishapp.study.ReadingCache
import com.xuesui.englishapp.study.ReadingTargetMarker
import com.xuesui.englishapp.study.prepareReadingParagraph
import java.time.LocalDate
import kotlin.system.measureNanoTime
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StudyWorkloadTest {
    private val day = LocalDate.of(2026, 12, 15)
    private val queries = listOf("t", "ti", "tid", "tide")

    @Test fun repeatedStudyUpdates() {
        val paragraphs = (1..1412).chunked(12).mapIndexed { index, numbers ->
            val text = StringBuilder()
            val targets = numbers.mapIndexed { position, number ->
                val start = text.length
                text.append("A$number. tide$number")
                val target = TargetEntity(number.toLong(), 1, index.toLong(), "A$number", "tide$number", "潮",
                    start, text.length, 0, 1, position)
                text.append(" in the harbour. ")
                target
            }
            StudySegmentWithTargets(StudySegmentEntity(index.toLong(), 1, index, text.toString(), "潮"), targets)
        }
        assertEquals(118, paragraphs.size)
        val updates = List(2) { version ->
            paragraphs.map { row ->
                row.copy(segment = row.segment.copy(dictationText = if (row.segment.position == 10) "draft$version" else "",
                    chineseVisible = row.segment.position == 10 && version == 1), targets = row.targets.map { it.copy() })
            }
        }
        val reference = legacyReading(paragraphs)
        val cache = ReadingCache()
        val original = cache.update(paragraphs)
        assertEquals(reference, original.paragraphs)
        measure("reading-1412") { i ->
            val output = cache.update(updates[i % 2])
            assertSame(original.paragraphs, output.paragraphs)
            assertEquals("draft${i % 2}", output.rows[10].segment.dictationText)
            assertEquals(i % 2 == 1, output.rows[10].segment.chineseVisible)
        }
        val moved = paragraphs.first().let { it.copy(targets = it.targets.map { target -> target.copy(englishStart = 1) }) }
        assertNotNull(cache.update(listOf(moved) + paragraphs.drop(1)).error)
        val changed = paragraphs.first().let { it.copy(segment = it.segment.copy(englishText = it.segment.englishText + " New.")) }
        val refreshed = cache.update(listOf(changed) + paragraphs.drop(1))
        assertNull(refreshed.error)
        assertEquals(reference.first() + " New.", refreshed.paragraphs.first())
        assertSame(original.paragraphs.last(), refreshed.paragraphs.last())
    }

    private fun legacyReading(rows: List<StudySegmentWithTargets>): List<String> =
        rows.sortedBy { it.segment.position }.map { row ->
            val markers = row.targets.map { ReadingTargetMarker(it.key, it.english, it.englishStart, it.englishEnd) }
            (prepareReadingParagraph(row.segment.englishText, markers) as ReadingParagraphPreparation.Ready).text
        }

    @Test fun cardWorkloads() {
        for (count in listOf(1412, 10000)) {
            val cards = List(count) { WordCard("A$it", if (it % 7 == 0) "tide$it" else "time$it", "词$it") }
            val sources = listOf(CardSource("article", "A", cards), CardSource("studio", "B", cards.take(100)))
            val rows = cards.mapIndexed { i, card -> CardProgress(card.identity, 1, day.toEpochDay() + i % 2, 0) }
            val index = rows.associateBy { it.identity }
            measure("grade-projection-$count") { i ->
                val card = cards[i % count]
                val graded = rateCard(card, index[card.identity], Rating.KNOWN, day, defaultIntervals)
                assertEquals(2, graded.stage)
            }
            measure("due-$count") {
                assertEquals(count / 2, reviewCandidates(sources, null, ReviewFilter.DUE, index, day).size)
            }
            measure("typing-$count") {
                // CPU work after a burst settles. The separate cancellation test exercises the timer.
                val matches = matchingCards(cards, queries.last()) {}
                assertEquals((count + 6) / 7, matches.size)
            }
            assertEquals(count, reviewCandidates(sources, null, ReviewFilter.DUE, index, day.plusDays(1)).size)
        }
    }

    @Test fun staleSearchCancelsAndCurrentSearchPreservesOrder() = runBlocking {
        val cards = List(10000) { WordCard("A$it", "tide$it", "潮$it") }
        val previous = queries.dropLast(1).map { query ->
            async(start = CoroutineStart.UNDISPATCHED) { searchCards(cards, query) }
        }
        previous.forEach { it.cancelAndJoin() }
        assertTrue(previous.all { it.isCancelled })
        assertEquals(cards, searchCards(cards, "TiDe"))
        assertEquals(listOf(cards.last()), searchCards(cards, "潮9999"))
        assertSame(cards, searchCards(cards, ""))
        var blocks = 0
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            matchingCards(cards, "missing") {
                if (++blocks == 2) throw java.util.concurrent.CancellationException()
            }
        }
        assertEquals(2, blocks)
    }

    private fun measure(name: String, run: (Int) -> Unit) {
        repeat(15, run)
        val samples = LongArray(61) { i -> measureNanoTime { run(i + 15) } }.sorted()
        println("$name median_ns=${samples[30]} p95_ns=${samples[57]}")
    }
}
