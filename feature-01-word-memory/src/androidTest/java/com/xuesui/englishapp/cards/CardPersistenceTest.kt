package com.xuesui.englishapp.cards

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xuesui.englishapp.data.NotebookEntity
import com.xuesui.englishapp.data.StudySegmentEntity
import com.xuesui.englishapp.data.TargetEntity
import com.xuesui.englishapp.data.WordMemoryDatabase
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardPersistenceTest {
    @Test fun articleAndStudioShareOnlyIdenticalCardsAndRatedSessionSurvivesReopen() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val filename = "cards-test-${UUID.randomUUID()}.db"
        val articles = Room.inMemoryDatabaseBuilder(context, WordMemoryDatabase::class.java).build()
        fun open() = Room.databaseBuilder(context, CardDatabase::class.java, filename).build()
        var db = open()
        val card = WordCard("A0001", "harbour", "港口")
        val legacy = card.copy(word = "port")
        val cards = listOf(legacy, card)
        try {
            val book = articles.notebookDao().insertNotebook(NotebookEntity(title = "船", originalFileName = "船.docx",
                segmentCount = 1, targetCount = 1, createdAt = 1, updatedAt = 1))
            val segment = articles.notebookDao().insertSegment(StudySegmentEntity(notebookId = book, position = 0,
                englishText = "harbour", chineseText = "港口", chineseVisible = true, dictationText = "旧默写"))
            articles.notebookDao().insertTargets(listOf(TargetEntity(notebookId = book, segmentId = segment, key = card.id,
                english = card.word, chinese = card.chinese, englishStart = 0, englishEnd = 7, chineseStart = 0, chineseEnd = 2, position = 0)))

            var repo = CardRepository(db, articles.articleCardDao())
            repo.importDeck(cards, "选词")
            repo.start(cards, true, null)
            val original = repo.current.first()!!.session
            repo.flip(original, true)
            val token = original.token
            db.close()
            db = open()
            repo = CardRepository(db, articles.articleCardDao())
            val revealed = repo.current.first()!!
            assertEquals(token, revealed.session.token)
            assertTrue(revealed.session.chineseFirst && revealed.session.revealed)
            assertEquals(legacy, revealed.card)

            val day = LocalDate.of(2026,12,31)
            coroutineScope { List(2) { async { repo.grade(revealed.session, Rating.FORGOTTEN, day) } }.awaitAll() }
            repo.importDeck(cards, "改名的同一文件")
            repo.setIntervals(listOf(3,4,5,8,16,32))
            db.close()
            db = open()
            repo = CardRepository(db, articles.articleCardDao())
            val rated = repo.current.first()!!.session
            assertEquals(1, rated.completedCount)
            assertEquals(Rating.FORGOTTEN.name, rated.rating)
            val progress = db.dao().progressFor(cards.map { it.identity }).associateBy { it.identity }
            assertEquals(1, progress.size)
            assertEquals(1, progress.getValue(legacy.identity).mistakes)
            val sources = repo.sources.first()
            assertEquals(listOf(legacy), repo.candidates(sources, null, ReviewFilter.DUE, day.plusDays(1)))
            assertEquals(listOf(card), repo.candidates(sources, null, ReviewFilter.NEW, day))
            assertEquals(2, sources.size)
            assertEquals(listOf(card, legacy), reviewCandidates(sources, null, ReviewFilter.ALL, progress, day))
            assertEquals(listOf(legacy), reviewCandidates(sources, null, ReviewFilter.DUE, progress, day.plusDays(1)))
            assertEquals(3, repo.intervals.first().first())
            repo.advance(rated)
            repo.advance(rated)
            assertEquals(card, repo.current.first()!!.card)
            assertFalse(repo.current.first()!!.session.revealed)
            val preserved = articles.notebookDao().getSegments(book).single().segment
            assertEquals("旧默写", preserved.dictationText)
            assertTrue(preserved.chineseVisible)
        } finally {
            db.close()
            articles.close()
            context.deleteDatabase(filename)
        }
        Unit
    }
}
