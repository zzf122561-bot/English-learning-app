package com.xuesui.englishapp.media

import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Bounded, strict JSON: Android's JSONObject silently accepts duplicate names and coercions. */
internal object StrictJson {
    fun parse(bytes: ByteArray): Any? {
        val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        require(!text.startsWith('\uFEFF')) { "JSON 不允许 BOM" }
        return Parser(text).parse()
    }

    private class Parser(val text: String) {
        var pos = 0
        var nodes = 0
        fun whitespace() { while (pos < text.length && text[pos] in " \r\n\t") pos++ }
        fun parse(): Any? { val result = value(0); whitespace(); require(pos == text.length) { "JSON 尾部有额外内容" }; return result }
        fun value(depth: Int): Any? {
            require(depth <= 32 && ++nodes <= 600_000) { "JSON 结构超限" }
            whitespace(); require(pos < text.length) { "JSON 不完整" }
            return when (text[pos]) {
                '{' -> {
                    pos++; whitespace(); val map = linkedMapOf<String, Any?>()
                    if (take('}')) map else {
                        do {
                            whitespace(); val key = string(); require(!map.containsKey(key)) { "JSON 重复字段：$key" }
                            whitespace(); expect(':'); map[key] = value(depth + 1); whitespace()
                        } while (take(','))
                        expect('}'); map
                    }
                }
                '[' -> {
                    pos++; whitespace(); val list = mutableListOf<Any?>()
                    if (take(']')) list else {
                        do { list += value(depth + 1); whitespace() } while (take(','))
                        expect(']'); list
                    }
                }
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> number()
            }
        }
        fun take(c: Char): Boolean = if (pos < text.length && text[pos] == c) { pos++; true } else false
        fun expect(c: Char) { require(take(c)) { "JSON 位置 $pos 应为 $c" } }
        fun literal(word: String, result: Any?): Any? { require(text.startsWith(word, pos)); pos += word.length; return result }
        fun string(): String {
            expect('"')
            val result = StringBuilder()
            while (true) {
                require(pos < text.length) { "JSON 字符串不完整" }
                val c = text[pos++]
                if (c == '"') break
                require(c >= ' ') { "JSON 字符串含控制字符" }
                if (c != '\\') result.append(c) else {
                    require(pos < text.length)
                    result.append(when (val escaped = text[pos++]) {
                        '"', '\\', '/' -> escaped
                        'b' -> '\b'; 'f' -> '\u000c'; 'n' -> '\n'; 'r' -> '\r'; 't' -> '\t'
                        'u' -> { require(pos + 4 <= text.length); val hex = text.substring(pos, pos + 4); require(hex.all { it in "0123456789abcdefABCDEF" }); pos += 4; hex.toInt(16).toChar() }
                        else -> error("JSON 转义无效")
                    })
                }
            }
            val out = result.toString()
            var i = 0
            while (i < out.length) {
                if (out[i].isHighSurrogate()) { require(i + 1 < out.length && out[i + 1].isLowSurrogate()) { "JSON 代理对无效" }; i += 2 }
                else { require(!out[i].isLowSurrogate()) { "JSON 代理对无效" }; i++ }
            }
            return out
        }
        fun number(): BigDecimal {
            val start = pos
            take('-')
            if (!take('0')) {
                require(pos < text.length && text[pos] in '1'..'9') { "JSON 数字无效" }
                while (pos < text.length && text[pos].isDigit()) pos++
            }
            if (take('.')) { val p = pos; while (pos < text.length && text[pos].isDigit()) pos++; require(pos > p) }
            if (pos < text.length && text[pos] in "eE") {
                pos++; if (pos < text.length && text[pos] in "+-") pos++
                val p = pos; while (pos < text.length && text[pos].isDigit()) pos++; require(pos > p)
            }
            require(pos - start in 1..80) { "JSON 数字过长" }
            val number = text.substring(start, pos).toBigDecimal()
            require(number.toDouble().isFinite()) { "JSON 数字必须有限" }
            return number
        }
    }
}

@Suppress("UNCHECKED_CAST")
internal fun Any?.obj(): Map<String, Any?> = this as? Map<String, Any?> ?: error("应为 JSON 对象")
internal fun Map<String, Any?>.str(key: String): String = this[key] as? String ?: error("缺少字符串 $key")
internal fun Map<String, Any?>.array(key: String): List<Any?> = this[key] as? List<Any?> ?: error("缺少数组 $key")
internal fun Map<String, Any?>.long(key: String): Long = (this[key] as? BigDecimal)?.longValueExact() ?: error("缺少整数 $key")
internal fun Map<String, Any?>.int(key: String): Int = Math.toIntExact(long(key))
internal fun Map<String, Any?>.hash(key: String): String = str(key).also { require(Regex("[0-9a-f]{64}").matches(it)) { "无效 SHA-256：$key" } }
