package com.xuesui.englishapp.cards

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

internal data class SourceRow(val sourceId: String, val title: String, @Embedded val card: WordCard)

@Dao
internal interface ArticleCardDao {
    @Query("""
        SELECT CAST(n.id AS TEXT) AS sourceId, n.title, t.targetKey AS id, t.english AS word, t.chinese
        FROM targets t JOIN study_segments s ON s.id = t.segmentId JOIN notebooks n ON n.id = s.notebookId
        ORDER BY n.id DESC, s.position, t.position, t.id
    """)
    fun observeArticleCards(): Flow<List<SourceRow>>
}

@Entity(tableName = "decks")
internal data class ImportedDeck(@PrimaryKey val deckId: String, val title: String)

@Entity(tableName = "deck_cards", primaryKeys = ["deckId", "position"])
internal data class ImportedCard(val deckId: String, val position: Int, @Embedded val card: WordCard)

@Entity(tableName = "queue")
internal data class QueueEntry(@PrimaryKey val position: Int, @Embedded val card: WordCard)

@Entity(tableName = "intervals")
internal data class ReviewIntervals(@PrimaryKey val slot: Int = 1, val days: String) {
    fun values() = days.split(",").map(String::toInt)
}

internal data class CurrentCard(@Embedded val session: ReviewSession, @Embedded(prefix = "card_") val card: WordCard?)

@Dao
internal interface CardDao {
    @Query("""
        SELECT d.deckId AS sourceId, d.title, c.id, c.word, c.chinese FROM decks d
        JOIN deck_cards c ON c.deckId = d.deckId ORDER BY d.rowid DESC, c.position
    """)
    fun imports(): Flow<List<SourceRow>>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertDeck(deck: ImportedDeck): Long
    @Insert suspend fun insertCards(cards: List<ImportedCard>)
    @Query("SELECT * FROM progress WHERE identity IN (:keys)")
    suspend fun progressFor(keys: List<String>): List<CardProgress>
    @Query("SELECT * FROM progress WHERE identity = :key") suspend fun progress(key: String): CardProgress?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(progress: CardProgress)
    @Query("SELECT * FROM intervals WHERE slot = 1") fun intervals(): Flow<ReviewIntervals?>
    @Query("SELECT * FROM intervals WHERE slot = 1") suspend fun getIntervals(): ReviewIntervals?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(intervals: ReviewIntervals)
    @Query("DELETE FROM queue") suspend fun clearQueue()
    @Insert suspend fun insertQueue(queue: List<QueueEntry>)
    @Query("SELECT * FROM queue WHERE position = :index") suspend fun entry(index: Int): QueueEntry?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(session: ReviewSession)
    @Query("SELECT * FROM review_session WHERE slot = 1") suspend fun session(): ReviewSession?
    @Query("""
        SELECT s.*, q.id AS card_id, q.word AS card_word, q.chinese AS card_chinese
        FROM review_session s LEFT JOIN queue q ON q.position = s.position WHERE s.slot = 1
    """)
    fun current(): Flow<CurrentCard?>
}

@Database(
    entities = [ImportedDeck::class, ImportedCard::class, QueueEntry::class, ReviewSession::class,
        CardProgress::class, ReviewIntervals::class],
    version = 1, exportSchema = true,
)
internal abstract class CardDatabase : RoomDatabase() {
    abstract fun dao(): CardDao

    companion object {
        @Volatile private var instance: CardDatabase? = null
        fun get(context: Context): CardDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, CardDatabase::class.java, "word-cards.db")
                .build().also { instance = it }
        }
    }
}
