package com.xuesui.englishapp.bridge

import com.xuesui.englishapp.contracts.StudyDocument
import com.xuesui.englishapp.contracts.StudyIdentity
import com.xuesui.englishapp.contracts.StudyParagraph
import com.xuesui.englishapp.contracts.StudyTarget
import com.xuesui.englishapp.data.StudySegmentEntity
import com.xuesui.englishapp.data.StudySegmentWithTargets
import com.xuesui.englishapp.data.TargetEntity
import com.xuesui.englishapp.docx.ParsedNotebook
import com.xuesui.englishapp.docx.ParsedStudySegment
import com.xuesui.englishapp.docx.ParsedTarget
import com.xuesui.englishapp.study.ReadingParagraphPreparation
import com.xuesui.englishapp.study.ReadingTargetMarker
import com.xuesui.englishapp.study.prepareReadingParagraph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyDocumentMappingTest {
    @Test
    fun storedEntitiesMatchSharedFixtureAndKeepTheirLearningFieldsUntouched() {
        val fixture = loadSharedFixture()
        val parsed = asLegacyDocx(fixture.document)
        val stored = parsed.segments.map { paragraph ->
            val segmentId = paragraph.position.toLong() + 7
            StudySegmentWithTargets(
                StudySegmentEntity(segmentId, 42, paragraph.position, paragraph.englishText, paragraph.chineseText,
                    dictationText = "已保存的默写", chineseVisible = true),
                paragraph.targets.map { target ->
                    TargetEntity(segmentId + 100, 42, segmentId, target.key, target.english, target.chinese,
                        target.englishStart, target.englishEnd, target.chineseStart, target.chineseEnd, target.position)
                },
            )
        }
        val mapped = StudyDocumentMapping.fromStored(parsed.title, stored)

        assertEquals(fixture.document, mapped)
        assertEquals(fixture.articleId, StudyIdentity.articleId(mapped))
        assertTrue(stored.all { it.segment.dictationText == "已保存的默写" && it.segment.chineseVisible })
        assertTrue(stored.all { it.segment.chineseText.startsWith("【中文译文】") })
    }

    @Test
    fun sharedFixtureActuallyFeedsDocxBridgeAndMatchesEveryExpectedHash() {
        val fixture = loadSharedFixture()
        val parsed = asLegacyDocx(fixture.document)
        val mapped = StudyDocumentMapping.fromParsed(parsed)

        assertEquals(fixture.document, mapped)
        assertEquals(fixture.articleId, StudyIdentity.articleId(mapped))
        assertEquals(fixture.paragraphIds, mapped.paragraphs.map(StudyIdentity::paragraphId))
        assertEquals(fixture.cleanEnglish, mapped.paragraphs.map(StudyIdentity::cleanEnglish))
        assertEquals(fixture.spokenHashes, mapped.paragraphs.map(StudyIdentity::spokenTextSha256))
        assertTrue(parsed.segments.all { it.chineseText.startsWith("【中文译文】") })
    }

    @Test
    fun packageMappingRoundTripsWithoutAddingLabelsOrChangingUtf16Ranges() {
        val fixture = loadSharedFixture()
        val normalized = StudyDocumentMapping.forPackage(fixture.document)
        val parsed = StudyDocumentMapping.toParsed(normalized, "renamed.docx")

        assertEquals(normalized, StudyDocumentMapping.fromParsed(parsed))
        assertEquals("renamed.docx", parsed.originalFileName)
        assertEquals(6, parsed.segments[1].targets.single().englishStart)
        assertTrue(parsed.segments.none { it.chineseText.startsWith("【中文译文】") })
    }

    @Test
    fun nfcAndNewlinesRecomputeRangesAfterNonBmpWithoutMutatingStoredText() {
        val english = "😀 Cafe\u0301\r\nA0001. apple costs 3.14 in 2026."
        val chinese = "【中文译文】😀 这是A0001. 苹果。"
        val englishStart = english.indexOf("A0001.")
        val chineseStart = chinese.indexOf("A0001.")
        val parsed = ParsedNotebook("Cafe\u0301", "nfc.docx", listOf(
            ParsedStudySegment(0, english, chinese, listOf(
                ParsedTarget("A0001", "apple", "苹果", englishStart, englishStart + 12,
                    chineseStart, chineseStart + 9, 0),
            )),
        ))

        val mapped = StudyDocumentMapping.fromParsed(parsed)
        val paragraph = mapped.paragraphs.single()

        assertEquals("Café", mapped.title)
        assertEquals("😀 Café\n".length, paragraph.targets.single().englishStart)
        assertEquals("😀 Café\napple costs 3.14 in 2026.", StudyIdentity.cleanEnglish(paragraph))
        assertEquals(english, parsed.segments.single().englishText)
        assertEquals(chinese, parsed.segments.single().chineseText)
    }

    @Test
    fun sameBodyWithDifferentTitleAndFilenameKeepsIdentityWhileBodyChangeDoesNot() {
        val parsed = asLegacyDocx(loadSharedFixture().document)
        val first = StudyDocumentMapping.fromParsed(parsed)
        val renamed = StudyDocumentMapping.fromParsed(parsed.copy(title = "Another Title", originalFileName = "other.docx"))
        val changed = first.copy(paragraphs = first.paragraphs.map { it.copy(english = it.english + "!") })

        assertEquals(StudyIdentity.articleId(first), StudyIdentity.articleId(renamed))
        assertNotEquals(StudyIdentity.articleId(first), StudyIdentity.articleId(changed))
    }

    @Test
    fun chineseTargetsCanHaveDifferentOrderWithoutChangingPairing() {
        val english = "Use A0001. apple and A0002. orbit."
        val chinese = "A0002. 轨道遇见A0001. 苹果。"
        val document = StudyDocument("Order", listOf(StudyParagraph(0, english, chinese, listOf(
            target(english, chinese, "A0001", "apple", "苹果"),
            target(english, chinese, "A0002", "orbit", "轨道"),
        ))))
        val mapped = StudyDocumentMapping.fromParsed(asLegacyDocx(document))

        assertEquals(document, mapped)
        assertEquals(listOf("A0001", "A0002"), mapped.paragraphs.single().targets.map { it.key })
        assertTrue(mapped.paragraphs.single().targets[0].chineseStart > mapped.paragraphs.single().targets[1].chineseStart)
    }

    @Test
    fun legacyNumericKeysAndWhitespaceStillBridgeButCannotMasqueradeAsNewPackage() {
        val english = "In 2026, 1048.  reconnect costs 3.14."
        val chinese = "【中文译文】1048.  重新连接。"
        val parsed = ParsedNotebook("Legacy", "old.docx", listOf(
            ParsedStudySegment(0, english, chinese, listOf(
                ParsedTarget("1048", "reconnect", "重新连接", 9, 25, 6, 17, 0),
            )),
        ))
        val mapped = StudyDocumentMapping.fromParsed(parsed)

        assertEquals("In 2026, reconnect costs 3.14.", StudyIdentity.cleanEnglish(mapped.paragraphs.single()))
        assertThrows(IllegalArgumentException::class.java) { StudyDocumentMapping.forPackage(mapped) }
    }

    @Test
    fun commonFixtureReadingCleanerMatchesProtocolWithoutDeletingOrdinaryNumbers() {
        val fixture = loadSharedFixture()
        val parsed = asLegacyDocx(fixture.document)
        val cleaned = parsed.segments.map { segment ->
            val result = prepareReadingParagraph(segment.englishText, segment.targets.map { target ->
                ReadingTargetMarker(target.key, target.english, target.englishStart, target.englishEnd)
            })
            (result as ReadingParagraphPreparation.Ready).text
        }

        assertEquals(fixture.cleanEnglish, cleaned)
        assertTrue(cleaned.first().contains("2026") && cleaned.first().contains("3.14"))
        assertTrue(cleaned.last().contains("😀") && cleaned.last().contains("X100"))
    }

    @Test
    fun malformedSpanAndSplitSurrogateAreRejectedBeforePersistence() {
        val document = loadSharedFixture().document
        val paragraph = document.paragraphs[1]
        val splitSurrogate = document.copy(paragraphs = listOf(paragraph.copy(
            index = 0, targets = listOf(paragraph.targets.single().copy(englishStart = 1)),
        )))
        val mismatch = document.copy(paragraphs = listOf(document.paragraphs[0].copy(
            targets = listOf(document.paragraphs[0].targets.single().copy(englishEnd = 14)),
        )))

        assertThrows(IllegalArgumentException::class.java) { StudyDocumentMapping.forPackage(splitSurrogate) }
        assertThrows(IllegalArgumentException::class.java) { StudyDocumentMapping.forPackage(mismatch) }
    }

    private fun asLegacyDocx(document: StudyDocument): ParsedNotebook {
        val parsed = StudyDocumentMapping.toParsed(document, "fixture.docx")
        return parsed.copy(segments = parsed.segments.map { segment -> segment.copy(
            chineseText = "【中文译文】" + segment.chineseText,
            targets = segment.targets.map { it.copy(chineseStart = it.chineseStart + 6, chineseEnd = it.chineseEnd + 6) },
        ) })
    }

    private fun target(englishText: String, chineseText: String, key: String, english: String, chinese: String) =
        StudyTarget(key, english, chinese, englishText.indexOf("$key. "), englishText.indexOf("$key. ") + key.length + 2 + english.length,
            chineseText.indexOf("$key. "), chineseText.indexOf("$key. ") + key.length + 2 + chinese.length)

    // Reads the fixed shared JSON vector as test input, not a duplicated Kotlin fixture.
    // This deliberately small reader is only for the manager-owned, unescaped fixture fields.
    private fun loadSharedFixture(): Fixture {
        val json = requireNotNull(javaClass.getResourceAsStream("/identity-v1.json")).bufferedReader().use { it.readText() }
        val documentJson = json.substringBefore("\"articleId\"")
        val paragraphs = Regex("""\{\s*"index"\s*:\s*(\d+),\s*"english"\s*:\s*"([^"]*)",\s*"chinese"\s*:\s*"([^"]*)",\s*"targets"\s*:\s*\[(.*?)\]\s*}""",
            RegexOption.DOT_MATCHES_ALL).findAll(documentJson).map { match ->
            val targets = Regex("""\{(.*?)}""", RegexOption.DOT_MATCHES_ALL).findAll(match.groupValues[4]).map { target ->
                val body = target.groupValues[1]
                StudyTarget(string(body, "key"), string(body, "english"), string(body, "chinese"),
                    number(body, "englishStart"), number(body, "englishEnd"), number(body, "chineseStart"), number(body, "chineseEnd"))
            }.toList()
            StudyParagraph(match.groupValues[1].toInt(), match.groupValues[2], match.groupValues[3], targets)
        }.toList()
        require(paragraphs.size == 2 && paragraphs.sumOf { it.targets.size } == 2)
        return Fixture(StudyDocument(string(documentJson, "title"), paragraphs), string(json, "articleId"),
            strings(json, "paragraphId"), strings(json, "cleanEnglish"), strings(json, "spokenTextSha256"))
    }

    private fun number(json: String, key: String): Int =
        Regex(""""$key"\s*:\s*(\d+)""").find(json)!!.groupValues[1].toInt()

    private fun string(json: String, key: String): String = strings(json, key).first()

    private fun strings(json: String, key: String): List<String> =
        Regex(""""$key"\s*:\s*"([^"\\]*)"""").findAll(json).map { it.groupValues[1] }.toList()

    private data class Fixture(
        val document: StudyDocument, val articleId: String,
        val paragraphIds: List<String>, val cleanEnglish: List<String>, val spokenHashes: List<String>,
    )
}
