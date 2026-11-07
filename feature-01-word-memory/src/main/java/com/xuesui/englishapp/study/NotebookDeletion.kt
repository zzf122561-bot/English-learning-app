package com.xuesui.englishapp.study

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal data class DeletedStudyDocument(val documentId: String, val articleId: String?)

internal enum class NotebookDeletionFailure { DATABASE, NOTIFICATION }

internal suspend fun deleteNotebookAndNotify(
    notebookId: Long,
    deleteNotebook: suspend (Long) -> DeletedStudyDocument?,
    onDocumentDeleted: (String, String?) -> Unit,
): NotebookDeletionFailure? = withContext(NonCancellable) {
    // Once deletion is confirmed, finish the commit-to-host handoff even if the
    // screen/row disappears. The host owns durable audio cleanup and retries.
    val deleted = try {
        deleteNotebook(notebookId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        return@withContext NotebookDeletionFailure.DATABASE
    } ?: return@withContext null

    try {
        onDocumentDeleted(deleted.documentId, deleted.articleId)
        null
    } catch (_: Exception) {
        // Notification failure must not be reported as a rolled-back deletion.
        NotebookDeletionFailure.NOTIFICATION
    }
}
