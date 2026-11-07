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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudyDocumentGatewayTest {
    private lateinit var database: WordMemoryDatabase
    private lateinit var repository: NotebookRepository
    private lateinit var gateway: RoomStudyDocumentGateway

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), WordMemoryDatabase::class.java)
            .build()
        repository = NotebookRepository(database)
        gateway = RoomStudyDocumentGateway(database)
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun repeatedPackagePreservesNotebookIdEveryStudyStateAndOriginalDisplay() = runBlocking {
        val document = document()
        val first = gateway.importDocument(document, "original.docx")
        val notebookId = first.documentId.substringAfter(':').toLong()
        val segmentId = database.notebookDao().getSegments(notebookId).first().segment.id
        repository.renameNotebook(notebookId, "My local title")
        repository.setFontLevel(notebookId, 9)
        repository.setLastPosition(notebookId, 1)
        repository.setDictationText(segmentId, "保存我的默写 😀")
        repository.setChineseVisible(segmentId, true)
        val before = database.notebookDao().getNotebook(notebookId)
        val segmentsBefore = database.notebookDao().getSegments(notebookId)

        val repeated = gateway.importDocument(document.copy(title = "Different exported title"), "renamed.docx")

        assertTrue(first.created)
        assertFalse(repeated.created)
        assertEquals(first.documentId, repeated.documentId)
        assertEquals(before, database.notebookDao().getNotebook(notebookId))
        assertEquals(segmentsBefore, database.notebookDao().getSegments(notebookId))
        assertEquals(1, notebookCount())
        assertTrue(database.notebookIdentityDao().unindexedNotebooks().isEmpty())
        assertEquals("My local title", gateway.getDocument(first.documentId)!!.title)
    }

    @Test
    fun oldDocxWithNoHashMatchesPackageWithoutMergingExistingDuplicates() = runBlocking {
        val document = document()
        val parsed = StudyDocumentMapping.toParsed(document, "old.docx").let { parsed ->
            parsed.copy(segments = parsed.segments.map { segment -> segment.copy(
                chineseText = "【中文译文】" + segment.chineseText,
                targets = segment.targets.map { it.copy(chineseStart = it.chineseStart + 6, chineseEnd = it.chineseEnd + 6) },
            ) })
        }
        val oldId = repository.importNotebook(parsed)
        val duplicateId = repository.importNotebook(parsed)
        val before = database.notebookDao().getSegments(oldId)
        val articleId = StudyIdentity.articleId(document)

        assertEquals("word-memory:$oldId", gateway.findByArticleId(articleId)!!.documentId)
        assertEquals("word-memory:$oldId", gateway.importDocument(document, "new.docx").documentId)
        assertEquals(before, database.notebookDao().getSegments(oldId))
        assertEquals(document, gateway.getDocument("word-memory:$duplicateId"))
        assertEquals(2, notebookCount())
    }

    @Test
    fun parallelImportsAcrossGatewayInstancesCreateOnlyOneNotebook() = runBlocking {
        val results = (1..8).map {
            async(Dispatchers.Default) { RoomStudyDocumentGateway(database).importDocument(document(), "parallel.docx") }
        }.awaitAll()

        assertEquals(1, results.count { it.created })
        assertEquals(1, results.map { it.documentId }.distinct().size)
        assertEquals(1, notebookCount())
    }

    @Test
    fun changedContentCreatesNewDocumentAndDeletedMappingDoesNotReturnDeadId() = runBlocking {
        val document = document()
        val original = gateway.importDocument(document, "one.docx")
        val changed = document.copy(paragraphs = document.paragraphs.map { it.copy(english = it.english + "!") })
        val second = gateway.importDocument(changed, "two.docx")
        assertNotEquals(original.articleId, second.articleId)
        assertNotEquals(original.documentId, second.documentId)
        assertEquals(document, gateway.getDocument(original.documentId))

        repository.deleteNotebook(original.documentId.substringAfter(':').toLong())
        assertNull(gateway.findByArticleId(original.articleId))
        assertNull(gateway.getDocument(original.documentId))
        assertTrue(gateway.importDocument(document, "again.docx").created)
    }

    @Test
    fun invalidPackageCannotLeavePartialNotebook() = runBlocking {
        val document = document()
        val invalid = document.copy(paragraphs = listOf(document.paragraphs.first().copy(
            targets = listOf(document.paragraphs.first().targets.single().copy(englishEnd = 8)),
        )))
        try {
            gateway.importDocument(invalid, "invalid.docx")
            fail("Invalid spans must be rejected")
        } catch (_: IllegalArgumentException) {
            assertEquals(0, notebookCount())
        }
        assertNull(gateway.getDocument("other:1"))
    }

    @Test
    fun storageFailureDuringInsertRollsBackNotebookSegmentsAndIdentity() = runBlocking {
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER reject_package_target BEFORE INSERT ON targets
            BEGIN SELECT RAISE(ABORT, 'test storage failure'); END
        """.trimIndent())
        try {
            gateway.importDocument(document(), "failed-write.docx")
            fail("The injected storage failure must abort import")
        } catch (_: android.database.sqlite.SQLiteException) {
            assertEquals(0, notebookCount())
            database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM study_segments").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
            assertNull(gateway.findByArticleId(StudyIdentity.articleId(document())))
        }
    }

    @Test
    fun reopeningPersistentDatabaseRetainsIdentityAndStudyState() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val databaseName = "word-memory-gateway-reopen-test.db"
        context.deleteDatabase(databaseName)
        fun open() = Room.databaseBuilder(context, WordMemoryDatabase::class.java, databaseName).build()
        var persisted = open()
        try {
            val first = RoomStudyDocumentGateway(persisted).importDocument(document(), "restart.docx")
            val notebookId = first.documentId.substringAfter(':').toLong()
            NotebookRepository(persisted).setFontLevel(notebookId, 10)
            persisted.close()
            persisted = open()
            val repeated = RoomStudyDocumentGateway(persisted).importDocument(document(), "restart-again.docx")
            assertEquals(first.documentId, repeated.documentId)
            assertFalse(repeated.created)
            assertEquals(10, persisted.notebookDao().getNotebook(notebookId)!!.fontLevel)
        } finally {
            persisted.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun notebookCount(): Int = database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM notebooks").use {
        it.moveToFirst()
        it.getInt(0)
    }

    private fun document() = StudyDocument("Notebook", listOf(
        StudyParagraph(0, "An A0001. apple costs 3.14 in 2026.", "一个A0001. 苹果在2026年卖3.14。",
            listOf(StudyTarget("A0001", "apple", "苹果", 3, 15, 2, 11))),
        StudyParagraph(1, "😀 We A0002. explore the café with Model X100.", "😀 我们带着X100型号设备A0002. 探索咖啡馆。",
            listOf(StudyTarget("A0002", "explore", "探索", 6, 20, 15, 24))),
    ))
}
