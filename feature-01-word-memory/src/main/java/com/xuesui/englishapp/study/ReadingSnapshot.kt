package com.xuesui.englishapp.study

import com.xuesui.englishapp.data.StudySegmentWithTargets

internal class ReadingSnapshot(
    val rows: List<StudySegmentWithTargets>,
    val paragraphs: List<String>,
    val error: String?,
)

// One collector owns one notebook. Keep only its latest content and prepared spans.
internal class ReadingCache {
    private var previous = emptyMap<Long, PreparedRow>()
    private var snapshot: ReadingSnapshot? = null

    private class PreparedRow(
        val row: StudySegmentWithTargets,
        val preparation: ReadingParagraphPreparation,
    )

    fun update(rows: List<StudySegmentWithTargets>): ReadingSnapshot {
        val last = snapshot
        var changed = last == null || last.rows.size != rows.size
        val prepared = rows.mapIndexed { index, row ->
            val old = previous[row.segment.id]
            if (old == null || old.row.segment.englishText != row.segment.englishText || old.row.targets != row.targets) {
                changed = true
                val markers = row.targets.map { ReadingTargetMarker(it.key, it.english, it.englishStart, it.englishEnd) }
                PreparedRow(row, prepareReadingParagraph(row.segment.englishText, markers))
            } else {
                if (last?.rows?.getOrNull(index)?.segment?.id != row.segment.id) changed = true
                if (old.row.segment == row.segment) old else PreparedRow(row, old.preparation)
            }
        }
        previous = prepared.associateBy { it.row.segment.id }
        val ordered = prepared.map { it.row }
        if (last != null && !changed) {
            return ReadingSnapshot(ordered, last.paragraphs, last.error).also { snapshot = it }
        }
        val paragraphs = ArrayList<String>(rows.size)
        var error: String? = null
        for ((index, item) in prepared.withIndex()) {
            when (val result = item.preparation) {
                is ReadingParagraphPreparation.Ready -> paragraphs.add(result.text)
                is ReadingParagraphPreparation.Invalid -> {
                    error = "第 ${index + 1} 段暂时无法朗读：${result.reason}"
                    paragraphs.clear()
                    break
                }
            }
        }
        return ReadingSnapshot(ordered, paragraphs, error).also { snapshot = it }
    }
}
