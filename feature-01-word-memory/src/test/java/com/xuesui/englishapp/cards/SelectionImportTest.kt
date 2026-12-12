package com.xuesui.englishapp.cards

import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.*
import org.junit.Test

class SelectionImportTest {
    private val fixture = """{"format":"saber-export-selection-v1","order":["A0002","A0001"],"records":[{"id":"A0001","word":"harbour","chinese":"港口"},{"id":"A0002","word":"tide","chinese":"潮汐"}]}"""

    @Test fun studioOrderWinsOverRecordOrderAndExtraFieldsAreIgnored() {
        val text = fixture.replace("\"records\":", "\"unknown\":{\"nested\":[null,1]},\"records\":")
        assertEquals(listOf(WordCard("A0002","tide","潮汐"), WordCard("A0001","harbour","港口")), parse(text))
        assertEquals(parse(text), parse("\uFEFF$text"))
    }

    @Test fun deckIdentityIgnoresMetadataAndDetectsReorderingAndChangesInText() {
        val cards = parse(fixture)
        val same = parse(fixture.replace("\"records\":", "\"title\":\"new\",\"records\":"))
        assertEquals(SelectionImport.deckId(cards), SelectionImport.deckId(same))
        assertNotEquals(SelectionImport.deckId(cards), SelectionImport.deckId(cards.reversed()))
        assertNotEquals(SelectionImport.deckId(cards), SelectionImport.deckId(cards.map { it.copy(word = it.word + "s") }))
    }

    @Test fun duplicateMissingOrForeignIdsAndDuplicateRequiredFieldsAreRejected() {
        listOf(
            fixture.replace("[\"A0002\",\"A0001\"]", "[\"A0001\",\"A0001\"]"),
            fixture.replace("\"id\":\"A0002\"", "\"id\":\"A0001\""),
            fixture.replace("[\"A0002\",\"A0001\"]", "[\"A0002\"]"),
            fixture.replace("[\"A0002\",\"A0001\"]", "[\"A0003\",\"A0001\"]"),
            fixture.replace("\"word\":", "\"word\":\"extra\",\"word\":"),
            fixture.replace("\"order\":", "\"order\":[],\"order\":"),
            fixture.replace("\"chinese\":\"港口\"", "\"other\":\"港口\""),
        ).forEach(::reject)
    }

    @Test fun malformedJsonEncodingTypeAndInvalidTextAreRejected() {
        listOf(
            fixture + "{}", fixture.dropLast(1), fixture.replace("saber-export-selection-v1","v2"),
            fixture.replace("\"tide\"", "123"), fixture.replace("潮汐","   "),
            fixture.replace("harbour","z".repeat(4097)), fixture.replace("港口","\\ud800"),
            fixture.replace("\"A0001\"","\"A 0001\""),
            """{"format":"saber-export-selection-v1","order":[],"records":[]}""",
        ).forEach(::reject)
        assertThrows(Exception::class.java) { SelectionImport.read(ByteArrayInputStream(byteArrayOf(0xc3.toByte(), 0x28))) }
    }

    @Test fun oversizedUnknownMetadataAndCardCountAreBoundedDuringStreaming() {
        val prefix = fixture.dropLast(1) + ",\"extra\":\""
        val stream = object : InputStream() {
            var served = 0
            val bytes = prefix.toByteArray()
            override fun read(): Int {
                assertTrue(served <= SelectionImport.MAX_BYTES)
                val n = served++
                return if (n < bytes.size) bytes[n].toInt() and 255 else 'x'.code
            }
        }
        assertThrows(IllegalArgumentException::class.java) { SelectionImport.read(stream) }
        assertEquals(SelectionImport.MAX_BYTES + 1, stream.served)
        val ids = (0..SelectionImport.MAX_CARDS).joinToString(",") { "\"$it\"" }
        reject(fixture.replace("\"A0002\",\"A0001\"", ids))
    }

    private fun parse(s: String) = SelectionImport.read(s.byteInputStream())
    private fun reject(s: String) { assertThrows(Exception::class.java) { parse(s) } }
}
