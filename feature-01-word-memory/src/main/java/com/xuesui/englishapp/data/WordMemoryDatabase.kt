package com.xuesui.englishapp.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.xuesui.englishapp.cards.ArticleCardDao

@Database(
    entities = [NotebookEntity::class, StudySegmentEntity::class, TargetEntity::class, NotebookArticleIdEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class WordMemoryDatabase : RoomDatabase() {
    abstract fun notebookDao(): NotebookDao
    internal abstract fun notebookIdentityDao(): NotebookIdentityDao
    internal abstract fun articleCardDao(): ArticleCardDao

    companion object {
        @Volatile private var instance: WordMemoryDatabase? = null

        fun getInstance(context: Context): WordMemoryDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WordMemoryDatabase::class.java,
                    "word-memory.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notebooks ADD COLUMN fontLevel INTEGER NOT NULL DEFAULT 5",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS notebook_article_ids (
                        notebookId INTEGER NOT NULL,
                        articleId TEXT,
                        PRIMARY KEY(notebookId),
                        FOREIGN KEY(notebookId) REFERENCES notebooks(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_notebook_article_ids_articleId ON notebook_article_ids(articleId)")
            }
        }
    }
}
