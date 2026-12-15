package com.xuesui.englishapp.dictionary.engine.internal

import com.xuesui.englishapp.dictionary.engine.MdictEngineException
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class KeyIndexTest {
    @Test
    fun firstDuplicateWinsBeforeAndAfterExtendingTheIndex() {
        val index = KeyIndex(listOf("AAA", "ab", "aaa", "bC", "zzz", "AaA")
            .mapIndexed { i, s -> KeyRecord(s, i.toLong()) })
        assertEquals(0, index.exactKey("aaa"))
        assertEquals(4, index.exactKey("ZZZ"))
        assertEquals(0, index.exactKey("AAA"))
        assertEquals(null, index.exactKey("absent"))
        assertEquals(0, index.exactKey("AaA"))
        assertEquals(listOf(0, 2, 5), index.prefixOrdinals("AA", 24))
    }

    @Test
    fun keyOffsetsKeepBigEndianWidthAndRejectTruncation() {
        val cursor = ByteCursor(byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7, -1, 0))
        cursor.skip(1)
        assertEquals(0x01020304050607ffL, cursor.u64be())
        assertThrows(MdictEngineException::class.java) { cursor.u64be() }
        assertEquals(1, cursor.remaining)
        assertThrows(IllegalArgumentException::class.java) { ByteCursor(ByteArray(8) { -1 }).number(8) }
    }

    @Test
    fun matchesLinearLookupInFileOrderForUnsortedAndDuplicateKeys() {
        val source = listOf("z", "APPle", "", "App", "apple", "a", "APPly", "Ap", "B", "İ", "i",
            "\\Img\\X.PNG", "/img/X.png", "国", "国语", "😀", "😀a", "Σ", "AB", "B@")
        val index = KeyIndex(source.mapIndexed { i, s -> KeyRecord(s, i.toLong()) })
        fun canonical(s: String) = s.replace('/', '\\').lowercase(Locale.ROOT)
        for (value in source + listOf("/IMG/", "app", "appl", "unmatched", "APPLE", "i\u0307")) {
            val query = canonical(value)
            assertEquals(source.indices.firstOrNull { canonical(source[it]) == query }, index.exactKey(value))
            for (limit in listOf(-1, 0, 1, 3, 24, Int.MAX_VALUE)) {
                val expected = source.indices.filter { canonical(source[it]).startsWith(query) }
                    .take(limit.coerceAtLeast(0))
                assertEquals(expected, index.prefixOrdinals(value, limit))
            }
        }
    }

    @Test
    fun emptyIndexAndMissingPrefixesAreSafe() {
        val index = KeyIndex(emptyList())
        assertEquals(null, index.exactKey(""))
        for (prefix in listOf("", "x", "xyz")) assertEquals(emptyList<Int>(), index.prefixOrdinals(prefix, 1))
    }
}
