package com.xuesui.englishapp.study

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotebookDeletionTest {
    @Test
    fun callbackRunsOnceAfterDeleteHasCommitted() = runBlocking {
        val trace = mutableListOf<String>()
        val failure = deleteNotebookAndNotify(42, { id ->
            assertEquals(42L, id)
            trace += "commit"
            DeletedStudyDocument("word-memory:42", "article-hash")
        }) { documentId, articleId ->
            trace += "notify:$documentId:$articleId"
        }

        assertNull(failure)
        assertEquals(listOf("commit", "notify:word-memory:42:article-hash"), trace)
    }

    @Test
    fun databaseFailureDoesNotNotify() = runBlocking {
        var calls = 0
        val failure = deleteNotebookAndNotify(42, { throw IllegalStateException("storage failure") }) { _, _ -> calls++ }

        assertEquals(NotebookDeletionFailure.DATABASE, failure)
        assertEquals(0, calls)
    }

    @Test
    fun invalidLegacyIdentityStillNotifiesWithNullArticleId() = runBlocking {
        val events = mutableListOf<DeletedStudyDocument>()
        val failure = deleteNotebookAndNotify(42, { DeletedStudyDocument("word-memory:42", null) }) { documentId, articleId ->
            events += DeletedStudyDocument(documentId, articleId)
        }

        assertNull(failure)
        assertEquals(listOf(DeletedStudyDocument("word-memory:42", null)), events)
    }

    @Test
    fun alreadyDeletedRowDoesNotProduceAnotherEvent() = runBlocking {
        var calls = 0
        val failure = deleteNotebookAndNotify(42, { null }) { _, _ -> calls++ }

        assertNull(failure)
        assertEquals(0, calls)
    }

    @Test
    fun confirmedDeletionFinishesNotificationIfItsScreenScopeIsCancelled() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val continueCommit = CompletableDeferred<Unit>()
        var notifications = 0
        val job = launch {
            deleteNotebookAndNotify(42, {
                entered.complete(Unit)
                continueCommit.await()
                DeletedStudyDocument("word-memory:42", null)
            }) { _, _ -> notifications++ }
        }
        entered.await()
        job.cancel()
        continueCommit.complete(Unit)
        job.join()

        assertEquals(1, notifications)
    }

    @Test
    fun hostNotificationFailureIsSeparateFromDatabaseFailureAndIsNotRetried() = runBlocking {
        var deletions = 0
        var notifications = 0
        val failure = deleteNotebookAndNotify(42, {
            deletions++
            DeletedStudyDocument("word-memory:42", "article-hash")
        }) { _, _ ->
            notifications++
            throw IllegalStateException("host failure")
        }

        assertEquals(NotebookDeletionFailure.NOTIFICATION, failure)
        assertEquals(1, deletions)
        assertEquals(1, notifications)
    }
}
