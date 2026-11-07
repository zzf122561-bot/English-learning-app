package com.xuesui.englishapp.contracts

import org.junit.Assert.*
import org.junit.Test

class StudyIdentityTest {
    private fun fixture() = StudyDocument("Synthetic Study", listOf(
        StudyParagraph(0, "An A0001. apple costs 3.14 in 2026.", "一个A0001. 苹果在2026年卖3.14。",
            listOf(StudyTarget("A0001", "apple", "苹果", 3, 15, 2, 11))),
        StudyParagraph(1, "😀 We A0002. explore the café with Model X100.", "😀 我们带着X100型号设备A0002. 探索咖啡馆。",
            listOf(StudyTarget("A0002", "explore", "探索", 6, 20, 15, 24))),
    ))

    @Test fun matchesPythonProtocolVectorIncludingUtf16Offsets() {
        val document = fixture()
        StudyIdentity.validate(document)
        assertEquals("d5839eac6dec01b779652a356745a71c2cc630c9d28c1c9b682e9ea38f1e1d33", StudyIdentity.articleId(document))
        assertEquals("5154eaebb38c14398e17943a1bf7c9880cb3c8f58ee23f814f2355a4628248c6", StudyIdentity.paragraphId(document.paragraphs[0]))
        assertEquals("0c1cd0d34d895d7bcf5a798af2022eb859cb2075c92029f00e40bbf1bb97cb4b", StudyIdentity.paragraphId(document.paragraphs[1]))
        assertEquals("An apple costs 3.14 in 2026.", StudyIdentity.cleanEnglish(document.paragraphs[0]))
        assertEquals("f706a872be967b51a2b20d34bc4de1d170e42806725d99d2d9d0a133a6588751", StudyIdentity.spokenTextSha256(document.paragraphs[0]))
        assertEquals("33f64357cc768b76f2ff25901897b17f6aeec06241dc0b58bd404aa26957a6bf", StudyIdentity.spokenTextSha256(document.paragraphs[1]))
    }

    @Test fun titleDoesNotChangeIdentityButContentDoes() {
        val document = fixture()
        assertEquals(StudyIdentity.articleId(document), StudyIdentity.articleId(document.copy(title = "Renamed")))
        val changed = document.copy(paragraphs = document.paragraphs.map { it.copy(english = it.english + "!") })
        assertNotEquals(StudyIdentity.articleId(document), StudyIdentity.articleId(changed))
    }

    @Test fun normalizationRecomputesTargetPositions() {
        val paragraph = StudyParagraph(0, "Cafe\u0301 A0001. apple", "A0001. 苹果", listOf(StudyTarget("A0001", "apple", "苹果", 6, 18, 0, 9)))
        val normalized = StudyIdentity.normalizeDocument(StudyDocument("NFC", listOf(paragraph)))
        StudyIdentity.validate(normalized)
        assertEquals(5, normalized.paragraphs[0].targets[0].englishStart)
        assertEquals("Café apple", StudyIdentity.cleanEnglish(normalized.paragraphs[0]))
    }

    @Test fun invalidOffsetsAndDuplicateKeysFailBeforeImport() {
        val document = fixture()
        val bad = document.copy(paragraphs = listOf(document.paragraphs[0].copy(targets = listOf(document.paragraphs[0].targets[0].copy(englishEnd = 14)))))
        assertThrows(IllegalArgumentException::class.java) { StudyIdentity.validate(bad) }
        val duplicate = document.copy(paragraphs = listOf(document.paragraphs[0], document.paragraphs[0].copy(index = 1)))
        assertThrows(IllegalArgumentException::class.java) { StudyIdentity.validate(duplicate) }
        val surrogate = document.copy(paragraphs = listOf(document.paragraphs[1].copy(index = 0, targets = listOf(document.paragraphs[1].targets[0].copy(englishStart = 1)))))
        assertThrows(IllegalArgumentException::class.java) { StudyIdentity.validate(surrogate) }
    }
}
