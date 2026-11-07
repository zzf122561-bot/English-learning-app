package com.xuesui.englishapp.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xuesui.englishapp.bridge.RoomStudyDocumentGateway
import com.xuesui.englishapp.bridge.StudyDocumentMapping
import com.xuesui.englishapp.contracts.StudyDocument
import com.xuesui.englishapp.contracts.StudyIdentity
import com.xuesui.englishapp.contracts.StudyParagraph
import com.xuesui.englishapp.contracts.StudyTarget
import com.xuesui.englishapp.study.DeletedStudyDocument
import com.xuesui.englishapp.study.NotebookDeletionFailure
import com.xuesui.englishapp.study.deleteNotebookAndNotify
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookDeletionRepositoryTest {
    private lateinit var database: WordMemoryDatabase
    private lateinit var repository: NotebookRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), WordMemoryDatabase::class.java).build()
        repository = NotebookRepository(database)
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun committedDeletionReportsIdentityAndLeavesDuplicateAvailableForHostLookup() = runBlocking {
        val document = document()
        val parsed = StudyDocumentMapping.toParsed(document, "old.docx")
        val firstId = repository.importNotebook(parsed)
        val secondId = repository.importNotebook(parsed)
        val events = mutableListOf<DeletedStudyDocument>()
        val failure = deleteNotebookAndNotify(firstId, repository::deleteNotebookWithIdentity) { id, article ->
            events += DeletedStudyDocument(id, article)
            // Direct synchronous read verifies commit already happened before notification.
            database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM notebooks WHERE id = $firstId").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }

        assertNull(failure)
        assertEquals(listOf(DeletedStudyDocument("word-memory:$firstId", StudyIdentity.articleId(document))), events)
        assertEquals("word-memory:$secondId", RoomStudyDocumentGateway(database).findByArticleId(events.single().articleId!!)!!.documentId)
        assertNull(repository.deleteNotebookWithIdentity(firstId))
    }

    @Test
    fun unindexableLegacyDocumentCanStillBeDeletedWithNullIdentity() = runBlocking {
        val valid = StudyDocumentMapping.toParsed(document(), "old.docx")
        val invalid = valid.copy(segments = valid.segments.map { it.copy(
            targets = it.targets.map { target -> target.copy(englishEnd = 2) },
        ) })
        val id = repository.importNotebook(invalid)
        val deleted = repository.deleteNotebookWithIdentity(id)!!

        assertEquals("word-memory:$id", deleted.documentId)
        assertNull(deleted.articleId)
        assertNull(database.notebookDao().getNotebook(id))
    }

    @Test
    fun failedDeleteKeepsNotebookAndDoesNotReportEvent() = runBlocking {
        val id = repository.importNotebook(StudyDocumentMapping.toParsed(document(), "failed-delete.docx"))
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER reject_notebook_delete BEFORE DELETE ON notebooks
            BEGIN SELECT RAISE(ABORT, 'test deletion failure'); END
        """.trimIndent())
        var notifications = 0
        val failure = deleteNotebookAndNotify(id, repository::deleteNotebookWithIdentity) { _, _ -> notifications++ }

        assertEquals(NotebookDeletionFailure.DATABASE, failure)
        assertEquals(0, notifications)
        assertNotNull(database.notebookDao().getNotebook(id))
        assertEquals(1, database.notebookDao().getSegments(id).size)
    }

    private fun document() = StudyDocument("Notebook", listOf(
        StudyParagraph(0, "Use A0001. apple.", "A0001. 苹果。",
            listOf(StudyTarget("A0001", "apple", "苹果", 4, 16, 0, 9))),
    ))
}
