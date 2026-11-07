package com.xuesui.englishapp.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
internal interface NotebookIdentityDao {
    @Query("""
        SELECT notebooks.* FROM notebooks
        LEFT JOIN notebook_article_ids ON notebooks.id = notebook_article_ids.notebookId
        WHERE notebook_article_ids.notebookId IS NULL ORDER BY notebooks.id
    """)
    suspend fun unindexedNotebooks(): List<NotebookEntity>

    @Query("SELECT notebookId FROM notebook_article_ids WHERE articleId = :articleId ORDER BY notebookId LIMIT 1")
    suspend fun findNotebookId(articleId: String): Long?

    @Insert
    suspend fun insertIdentity(identity: NotebookArticleIdEntity)
}
