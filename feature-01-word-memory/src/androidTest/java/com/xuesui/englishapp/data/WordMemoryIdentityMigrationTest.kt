package com.xuesui.englishapp.data

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xuesui.englishapp.bridge.RoomStudyDocumentGateway
import com.xuesui.englishapp.contracts.StudyDocument
import com.xuesui.englishapp.contracts.StudyIdentity
import com.xuesui.englishapp.contracts.StudyParagraph
import com.xuesui.englishapp.contracts.StudyTarget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WordMemoryIdentityMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), WordMemoryDatabase::class.java)

    @Test
    fun migration2To3PreservesAllOldDataThenLazilyMatchesIncomingPackage() = runBlocking {
        helper.createDatabase(DATABASE_NAME, 2).apply {
            execSQL("""INSERT INTO notebooks
                (id,title,originalFileName,segmentCount,targetCount,lastSegmentIndex,fontLevel,createdAt,updatedAt)
                VALUES (42,'Old title','old.docx',1,1,0,9,100,200)""")
            execSQL("""INSERT INTO study_segments
                (id,notebookId,position,englishText,chineseText,dictationText,chineseVisible)
                VALUES (7,42,0,'Use A0001. apple.','【中文译文】A0001. 苹果。','我的默写 😀',1)""")
            execSQL("""INSERT INTO targets
                (id,notebookId,segmentId,targetKey,english,chinese,englishStart,englishEnd,chineseStart,chineseEnd,position)
                VALUES (9,42,7,'A0001','apple','苹果',4,16,6,15,0)""")
            close()
        }
        helper.runMigrationsAndValidate(DATABASE_NAME, 3, true, WordMemoryDatabase.MIGRATION_2_3).use { db ->
            db.query("SELECT COUNT(*) FROM notebook_article_ids").use { cursor ->
                cursor.moveToFirst()
                assertEquals(0, cursor.getInt(0))
            }
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.databaseBuilder(context, WordMemoryDatabase::class.java, DATABASE_NAME)
            .addMigrations(WordMemoryDatabase.MIGRATION_1_2, WordMemoryDatabase.MIGRATION_2_3)
            .build()
        try {
            val before = database.notebookDao().getNotebook(42)!!
            val segments = database.notebookDao().getSegments(42)
            val document = StudyDocument("New package title", listOf(
                StudyParagraph(0, "Use A0001. apple.", "A0001. 苹果。",
                    listOf(StudyTarget("A0001", "apple", "苹果", 4, 16, 0, 9))),
            ))
            val gateway = RoomStudyDocumentGateway(database)
            val binding = gateway.findByArticleId(StudyIdentity.articleId(document))!!
            assertEquals("word-memory:42", binding.documentId)
            assertFalse(gateway.importDocument(document, "renamed.docx").created)
            assertEquals(before, database.notebookDao().getNotebook(42))
            assertEquals(segments, database.notebookDao().getSegments(42))
            assertEquals(9, before.fontLevel)
            assertEquals("我的默写 😀", segments.single().segment.dictationText)
            assertTrue(segments.single().segment.chineseVisible)
            assertEquals(7L, segments.single().segment.id)
            assertEquals(9L, segments.single().targets.single().id)
            assertEquals(200L, before.updatedAt)
        } finally {
            database.close()
        }
    }

    @Test
    fun schema1StillHasAnExplicitForwardPathTo3() {
        helper.createDatabase("word-memory-1-to-3-test", 1).close()
        helper.runMigrationsAndValidate("word-memory-1-to-3-test", 3, true,
            WordMemoryDatabase.MIGRATION_1_2, WordMemoryDatabase.MIGRATION_2_3).close()
    }

    companion object {
        private const val DATABASE_NAME = "word-memory-2-to-3-identity-test"
    }
}
