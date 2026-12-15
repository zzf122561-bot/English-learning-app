package com.xuesui.englishapp.data

import androidx.room.withTransaction
import com.xuesui.englishapp.bridge.StudyDocumentMapping
import com.xuesui.englishapp.contracts.StudyIdentity
import com.xuesui.englishapp.docx.ParsedNotebook
import com.xuesui.englishapp.study.DeletedStudyDocument
import com.xuesui.englishapp.study.ReadingCache
import com.xuesui.englishapp.study.ReadingSnapshot
import com.xuesui.englishapp.study.StudyFontScale
import com.xuesui.englishapp.study.wordMemoryDocumentId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class NotebookRepository(
    private val database: WordMemoryDatabase,
) {
    private val dao = database.notebookDao()

    fun observeNotebooks(): Flow<List<NotebookEntity>> = dao.observeNotebooks()
    fun observeNotebook(notebookId: Long): Flow<NotebookEntity?> = dao.observeNotebook(notebookId)
    fun observeSegments(notebookId: Long): Flow<List<StudySegmentWithTargets>> = dao.observeSegments(notebookId)

    internal fun observeReading(notebookId: Long): Flow<ReadingSnapshot> = flow {
        val cache = ReadingCache()
        val targets = dao.observeReadingTargets(notebookId).distinctUntilChanged()
            .map { rows -> rows.groupBy { it.segmentId } }
        combine(dao.observeReadingRows(notebookId).distinctUntilChanged(), targets) { segments, bySegment ->
            cache.update(segments.map { StudySegmentWithTargets(it, bySegment[it.id].orEmpty()) })
        }.collect { emit(it) }
    }.flowOn(Dispatchers.Default)

    suspend fun importNotebook(parsed: ParsedNotebook): Long = database.withTransaction {
        val now = System.currentTimeMillis()
        val notebookId = dao.insertNotebook(
            NotebookEntity(
                title = parsed.title,
                originalFileName = parsed.originalFileName,
                segmentCount = parsed.segments.size,
                targetCount = parsed.targetCount,
                createdAt = now,
                updatedAt = now,
            ),
        )
        parsed.segments.forEach { parsedSegment ->
            val segmentId = dao.insertSegment(
                StudySegmentEntity(
                    notebookId = notebookId,
                    position = parsedSegment.position,
                    englishText = parsedSegment.englishText,
                    chineseText = parsedSegment.chineseText,
                ),
            )
            dao.insertTargets(
                parsedSegment.targets.map { target ->
                    TargetEntity(
                        notebookId = notebookId,
                        segmentId = segmentId,
                        key = target.key,
                        english = target.english,
                        chinese = target.chinese,
                        englishStart = target.englishStart,
                        englishEnd = target.englishEnd,
                        chineseStart = target.chineseStart,
                        chineseEnd = target.chineseEnd,
                        position = target.position,
                    )
                },
            )
        }
        notebookId
    }

    suspend fun renameNotebook(id: Long, title: String) =
        dao.renameNotebook(id, title.trim(), System.currentTimeMillis())

    suspend fun deleteNotebook(id: Long) { dao.deleteNotebook(id) }

    internal suspend fun deleteNotebookWithIdentity(id: Long): DeletedStudyDocument? = database.withTransaction {
        val notebook = dao.getNotebook(id) ?: return@withTransaction null
        val articleId = try {
            StudyIdentity.articleId(StudyDocumentMapping.fromStored(notebook.title, dao.getSegments(id)))
        } catch (_: IllegalArgumentException) {
            null
        }
        if (dao.deleteNotebook(id) == 1) {
            DeletedStudyDocument(wordMemoryDocumentId(id), articleId)
        } else {
            null
        }
    }
    suspend fun setChineseVisible(segmentId: Long, visible: Boolean) = dao.setChineseVisible(segmentId, visible)
    suspend fun setDictationText(segmentId: Long, text: String) = dao.setDictationText(segmentId, text)
    suspend fun setLastPosition(notebookId: Long, position: Int) =
        dao.setLastPosition(notebookId, position, System.currentTimeMillis())
    suspend fun setFontLevel(notebookId: Long, fontLevel: Int) =
        dao.setFontLevel(notebookId, StudyFontScale.normalize(fontLevel))
}
