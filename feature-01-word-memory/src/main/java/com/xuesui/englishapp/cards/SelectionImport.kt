package com.xuesui.englishapp.cards

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.FilterInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.security.MessageDigest

internal object SelectionImport {
    const val MAX_BYTES = 4 * 1024 * 1024
    const val MAX_CARDS = 10_000
    private const val FORMAT = "saber-export-selection-v1"

    fun read(input: InputStream): List<WordCard> {
        val decoder = Charsets.UTF_8.newDecoder()
        JsonReader(InputStreamReader(LimitedInput(input), decoder)).use { json ->
            json.strictness = Strictness.STRICT
            var format: String? = null
            var order: List<String>? = null
            var records: Map<String, WordCard>? = null
            json.beginObject()
            while (json.hasNext()) {
                when (json.nextName()) {
                    "format" -> { require(format == null); format = json.text(64) }
                    "order" -> { require(order == null); order = json.order() }
                    "records" -> { require(records == null); records = json.records() }
                    else -> json.skipValue()
                }
            }
            json.endObject()
            require(format == FORMAT && json.peek() == JsonToken.END_DOCUMENT) { "选词文件的格式不正确" }
            val ids = requireNotNull(order) { "缺少 order" }
            val cards = requireNotNull(records) { "缺少 records" }
            require(ids.isNotEmpty() && ids.toSet() == cards.keys) { "order 和 records 的编号集合须一致且非空" }
            return ids.map(cards::getValue)
        }
    }

    private fun JsonReader.order(): List<String> {
        val ids = LinkedHashSet<String>()
        beginArray()
        while (hasNext()) {
            require(ids.size < MAX_CARDS && ids.add(identifier())) { "选词编号重复或超过 ${MAX_CARDS} 张" }
        }
        endArray()
        return ids.toList()
    }

    private fun JsonReader.records(): Map<String, WordCard> {
        val cards = mutableMapOf<String, WordCard>()
        beginArray()
        while (hasNext()) {
            require(cards.size < MAX_CARDS) { "选词记录过多" }
            var id: String? = null
            var word: String? = null
            var chinese: String? = null
            beginObject()
            while (hasNext()) {
                when (nextName()) {
                    "id" -> { require(id == null); id = identifier() }
                    "word" -> { require(word == null); word = text(4096).trim() }
                    "chinese" -> { require(chinese == null); chinese = text(4096).trim() }
                    else -> skipValue()
                }
            }
            endObject()
            val card = WordCard(requireNotNull(id) { "缺少编号" }, requireNotNull(word) { "缺少英文" },
                requireNotNull(chinese) { "缺少中文" })
            require(cards.put(card.id, card) == null) { "records 中编号重复" }
        }
        endArray()
        return cards
    }

    private fun JsonReader.identifier() = text(128).also {
        require(it.none(Char::isWhitespace)) { "编号不能含空白" }
    }

    private fun JsonReader.text(limit: Int): String {
        require(peek() == JsonToken.STRING) { "编号、英文和中文必须为文本" }
        return nextString().also {
            require(it.isNotBlank() && it.length <= limit && it.none { ch -> ch.isISOControl() && ch !in "\r\n\t" }) {
                "选词文本为空、过长或含无效字符"
            }
            require(Charsets.UTF_8.newEncoder().canEncode(it)) { "选词文本含无效 Unicode" }
        }
    }

    fun deckId(cards: List<WordCard>): String {
        val hash = MessageDigest.getInstance("SHA-256")
        for (card in cards) {
            val bytes = card.identity.toByteArray(Charsets.UTF_8)
            hash.update(bytes.size.toString().toByteArray(Charsets.US_ASCII))
            hash.update(':'.code.toByte())
            hash.update(bytes)
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    private class LimitedInput(input: InputStream) : FilterInputStream(input) {
        private var remaining = MAX_BYTES
        override fun read(): Int = super.read().also { if (it >= 0) consume(1) }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            super.read(buffer, offset, minOf(length, remaining + 1)).also { if (it > 0) consume(it) }

        private fun consume(size: Int) {
            require(size <= remaining) { "选词文件超过 4 MiB" }
            remaining -= size
        }
    }
}
