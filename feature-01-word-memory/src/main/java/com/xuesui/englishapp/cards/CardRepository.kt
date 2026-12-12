package com.xuesui.englishapp.cards

import androidx.room.withTransaction
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class CardRepository(private val db: CardDatabase, articles: ArticleCardDao) {
    private val dao = db.dao()
    val sources = combine(
        articles.observeArticleCards().distinctUntilChanged().map { it.sources("article") },
        dao.imports().map { it.sources("studio") },
    ) { books, imports -> books + imports }
    val progress = dao.progress().map { rows -> rows.associateBy { it.identity } }
    val intervals = dao.intervals().map { it?.values() ?: defaultIntervals }
    val current = dao.current()

    suspend fun importDeck(cards: List<WordCard>, title: String): String {
        val id = SelectionImport.deckId(cards)
        db.withTransaction {
            if (dao.insertDeck(ImportedDeck(id, title)) != -1L) {
                dao.insertCards(cards.mapIndexed { index, card -> ImportedCard(id, index, card) })
            }
        }
        return "studio:$id"
    }

    suspend fun start(cards: List<WordCard>, chineseFirst: Boolean, expectedSession: String?) {
        require(cards.isNotEmpty())
        db.withTransaction {
            if (dao.session()?.token != expectedSession) return@withTransaction
            dao.clearQueue()
            dao.insertQueue(cards.mapIndexed(::QueueEntry))
            dao.save(ReviewSession(token = UUID.randomUUID().toString(), total = cards.size, chineseFirst = chineseFirst))
        }
    }

    suspend fun flip(s: ReviewSession, show: Boolean) = db.withTransaction {
        dao.session()?.flip(s.token, s.position, show)?.let { dao.save(it) }
    }

    suspend fun grade(s: ReviewSession, rating: Rating, today: LocalDate = LocalDate.now()) = db.withTransaction {
        val changed = dao.session()?.grade(s.token, s.position, rating) ?: return@withTransaction
        val card = checkNotNull(dao.entry(s.position)).card
        val prior = dao.progress(card.identity)
        dao.save(rateCard(card, prior, rating, today, dao.getIntervals()?.values() ?: defaultIntervals))
        dao.save(changed)
    }

    suspend fun advance(s: ReviewSession) = db.withTransaction {
        dao.session()?.advance(s.token, s.position)?.let { dao.save(it) }
    }

    suspend fun setIntervals(days: List<Int>) {
        require(validIntervals(days))
        dao.save(ReviewIntervals(days = days.joinToString(",")))
    }
}

private fun List<SourceRow>.sources(prefix: String): List<CardSource> =
    groupBy { it.sourceId }.map { (key, rows) ->
        CardSource("$prefix:$key", rows.first().title, rows.map { it.card })
    }
