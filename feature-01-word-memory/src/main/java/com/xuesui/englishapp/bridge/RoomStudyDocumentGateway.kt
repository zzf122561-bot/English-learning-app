package com.xuesui.englishapp.bridge

import androidx.room.withTransaction
import com.xuesui.englishapp.contracts.StudyDocument
import com.xuesui.englishapp.contracts.StudyDocumentBinding
import com.xuesui.englishapp.contracts.StudyDocumentGateway
import com.xuesui.englishapp.contracts.StudyIdentity
import com.xuesui.englishapp.data.NotebookArticleIdEntity
import com.xuesui.englishapp.data.NotebookRepository
import com.xuesui.englishapp.data.WordMemoryDatabase
import com.xuesui.englishapp.study.wordMemoryDocumentId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class RoomStudyDocumentGateway(
    private val database: WordMemoryDatabase,
) : StudyDocumentGateway {
    private val notebooks = database.notebookDao()
    private val identities = database.notebookIdentityDao()

    override suspend fun findByArticleId(articleId: String): StudyDocumentBinding? = withContext(Dispatchers.IO) {
        require(ARTICLE_ID.matches(articleId)) { "无效的文章指纹。" }
        database.withTransaction {
            indexExistingDocuments()
            identities.findNotebookId(articleId)?.let { binding(it, articleId, created = false) }
        }
    }

    override suspend fun getDocument(documentId: String): StudyDocument? = withContext(Dispatchers.IO) {
        val notebookId = documentId.removePrefix("word-memory:").toLongOrNull()
            ?.takeIf { it > 0 && wordMemoryDocumentId(it) == documentId }
            ?: return@withContext null
        database.withTransaction {
            val notebook = notebooks.getNotebook(notebookId) ?: return@withTransaction null
            StudyDocumentMapping.fromStored(notebook.title, notebooks.getSegments(notebookId))
        }
    }

    override suspend fun importDocument(document: StudyDocument, originalFileName: String): StudyDocumentBinding =
        withContext(Dispatchers.IO) {
            require(originalFileName.isNotBlank()) { "文件名不能为空。" }
            val normalized = StudyDocumentMapping.forPackage(document)
            val articleId = StudyIdentity.articleId(normalized)
            database.withTransaction {
                indexExistingDocuments()
                val existingId = identities.findNotebookId(articleId)
                if (existingId != null) {
                    binding(existingId, articleId, created = false)
                } else {
                    val notebookId = NotebookRepository(database).importNotebook(
                        StudyDocumentMapping.toParsed(normalized, originalFileName),
                    )
                    identities.insertIdentity(NotebookArticleIdEntity(notebookId, articleId))
                    binding(notebookId, articleId, created = true)
                }
            }
        }

    private suspend fun indexExistingDocuments() {
        // Run inside the same Room transaction as lookup/import. Old duplicate notebooks
        // remain separate; lookup deterministically selects the lowest notebook ID.
        identities.unindexedNotebooks().forEach { notebook ->
            val articleId = try {
                val document = StudyDocumentMapping.fromStored(notebook.title, notebooks.getSegments(notebook.id))
                StudyIdentity.articleId(document)
            } catch (_: IllegalArgumentException) {
                // Preserve malformed legacy content; never guess a hash or overwrite it.
                null
            }
            identities.insertIdentity(NotebookArticleIdEntity(notebook.id, articleId))
        }
    }

    private fun binding(notebookId: Long, articleId: String, created: Boolean) =
        StudyDocumentBinding(wordMemoryDocumentId(notebookId), articleId, created)

    companion object {
        private val ARTICLE_ID = Regex("[0-9a-f]{64}")
    }
}
