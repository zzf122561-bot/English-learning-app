package com.xuesui.englishapp.bridge

import com.xuesui.englishapp.contracts.StudyDocument
import com.xuesui.englishapp.contracts.StudyIdentity
import com.xuesui.englishapp.contracts.StudyParagraph
import com.xuesui.englishapp.contracts.StudyTarget
import com.xuesui.englishapp.data.StudySegmentWithTargets
import com.xuesui.englishapp.docx.ParsedNotebook
import com.xuesui.englishapp.docx.ParsedStudySegment
import com.xuesui.englishapp.docx.ParsedTarget

internal object StudyDocumentMapping {
    fun fromStored(title: String, segments: List<StudySegmentWithTargets>): StudyDocument = canonicalLegacy(
        StudyDocument(
            title = title,
            paragraphs = segments.sortedBy { it.segment.position }.mapIndexed { index, item ->
                StudyParagraph(
                    index = index,
                    english = item.segment.englishText,
                    chinese = item.segment.chineseText,
                    targets = item.targets.sortedBy { it.englishStart }.map { target ->
                        StudyTarget(
                            target.key, target.english, target.chinese,
                            target.englishStart, target.englishEnd, target.chineseStart, target.chineseEnd,
                        )
                    },
                )
            },
        ),
    )

    fun fromParsed(parsed: ParsedNotebook): StudyDocument = canonicalLegacy(
        StudyDocument(
            title = parsed.title,
            paragraphs = parsed.segments.sortedBy { it.position }.mapIndexed { index, segment ->
                StudyParagraph(
                    index, segment.englishText, segment.chineseText,
                    segment.targets.sortedBy { it.englishStart }.map { target ->
                        StudyTarget(
                            target.key, target.english, target.chinese,
                            target.englishStart, target.englishEnd, target.chineseStart, target.chineseEnd,
                        )
                    },
                )
            },
        ),
    )

    fun forPackage(document: StudyDocument): StudyDocument {
        val normalized = StudyIdentity.normalizeDocument(document)
        require(normalized.paragraphs.none { it.chinese.trimStart().startsWith(CHINESE_LABEL) }) {
            "学习包中文正文不应包含【中文译文】标记。"
        }
        StudyIdentity.validate(normalized)
        return normalized
    }

    fun toParsed(document: StudyDocument, originalFileName: String): ParsedNotebook {
        var targetPosition = 0
        return ParsedNotebook(
            title = document.title,
            originalFileName = originalFileName,
            segments = document.paragraphs.map { paragraph ->
                ParsedStudySegment(
                    position = paragraph.index,
                    englishText = paragraph.english,
                    chineseText = paragraph.chinese,
                    targets = paragraph.targets.map { target ->
                        ParsedTarget(
                            target.key, target.english, target.chinese,
                            target.englishStart, target.englishEnd, target.chineseStart, target.chineseEnd,
                            position = targetPosition++,
                        )
                    },
                )
            },
        )
    }

    private fun canonicalLegacy(document: StudyDocument): StudyDocument {
        val withoutLabels = document.copy(paragraphs = document.paragraphs.map { paragraph ->
            val labelStart = paragraph.chinese.indexOfFirst { !it.isWhitespace() }
            if (labelStart < 0 || !paragraph.chinese.startsWith(CHINESE_LABEL, labelStart)) {
                paragraph
            } else {
                val labelEnd = labelStart + CHINESE_LABEL.length
                require(paragraph.targets.all { it.chineseStart >= labelEnd }) { "目标范围与中文标记重叠。" }
                paragraph.copy(
                    chinese = paragraph.chinese.removeRange(labelStart, labelEnd),
                    targets = paragraph.targets.map { target -> target.copy(
                        chineseStart = target.chineseStart - CHINESE_LABEL.length,
                        chineseEnd = target.chineseEnd - CHINESE_LABEL.length,
                    ) },
                )
            }
        })
        return StudyIdentity.normalizeDocument(withoutLabels).also {
            StudyIdentity.validate(it, strictPackage = false)
        }
    }

    private const val CHINESE_LABEL = "【中文译文】"
}
