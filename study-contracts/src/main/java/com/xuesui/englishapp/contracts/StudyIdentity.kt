package com.xuesui.englishapp.contracts

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.text.Normalizer

object StudyIdentity {
    fun normalizeText(value: String): String = Normalizer.normalize(
        value.replace("\r\n", "\n").replace('\r', '\n'), Normalizer.Form.NFC,
    )

    fun normalizeDocument(document: StudyDocument): StudyDocument = document.copy(
        title = normalizeText(document.title),
        paragraphs = document.paragraphs.map { paragraph ->
            fun offset(text: String, index: Int): Int {
                require(index in 0..text.length && !splitsSurrogate(text, index)) { "Invalid UTF-16 offset" }
                return normalizeText(text.substring(0, index)).length
            }
            paragraph.copy(
                english = normalizeText(paragraph.english), chinese = normalizeText(paragraph.chinese),
                targets = paragraph.targets.map { target -> target.copy(
                    english = normalizeText(target.english), chinese = normalizeText(target.chinese),
                    englishStart = offset(paragraph.english, target.englishStart),
                    englishEnd = offset(paragraph.english, target.englishEnd),
                    chineseStart = offset(paragraph.chinese, target.chineseStart),
                    chineseEnd = offset(paragraph.chinese, target.chineseEnd),
                ) },
            )
        },
    )

    fun validate(document: StudyDocument, strictPackage: Boolean = true) {
        require(document.format == "story-document-v1") { "Unsupported document format" }
        require(document.title.isNotBlank() && document.title == normalizeText(document.title)) { "Invalid title" }
        require(document.paragraphs.size in 1..4096) { "Invalid paragraph count" }
        val keys = HashSet<String>()
        document.paragraphs.forEachIndexed { index, paragraph ->
            require(paragraph.index == index) { "Non-contiguous paragraph order" }
            require(paragraph.english.isNotBlank() && paragraph.chinese.isNotBlank()) { "Empty paragraph" }
            require(paragraph.english == normalizeText(paragraph.english) && paragraph.chinese == normalizeText(paragraph.chinese)) { "Non-normalized paragraph" }
            var previousEnd = 0
            paragraph.targets.forEach { target ->
                val pattern = if (strictPackage) Regex("A[0-9]{4,}") else Regex("[A-Za-z0-9][A-Za-z0-9_-]*")
                require(pattern.matches(target.key) && keys.add(target.key)) { "Invalid or duplicate target key" }
                require(target.english.isNotBlank() && target.chinese.isNotBlank()) { "Empty target" }
                require(target.englishStart >= previousEnd) { "Overlapping or unordered English targets" }
                verifySpan(paragraph.english, target.englishStart, target.englishEnd, target.key, target.english, strictPackage)
                verifySpan(paragraph.chinese, target.chineseStart, target.chineseEnd, target.key, target.chinese, strictPackage)
                previousEnd = target.englishEnd
            }
            var chineseEnd = 0
            paragraph.targets.sortedBy { it.chineseStart }.forEach {
                require(it.chineseStart >= chineseEnd) { "Overlapping Chinese targets" }
                chineseEnd = it.chineseEnd
            }
        }
    }

    private fun verifySpan(text: String, start: Int, end: Int, key: String, value: String, strict: Boolean) {
        require(start >= 0 && end > start && end <= text.length && !splitsSurrogate(text, start) && !splitsSurrogate(text, end)) { "Invalid target span" }
        val actual = text.substring(start, end)
        val valid = if (strict) actual == "$key. $value" else actual.matches(Regex("${Regex.escape(key)}\\.\\s+${Regex.escape(value)}", RegexOption.IGNORE_CASE))
        require(valid) { "Target text/span mismatch: $key" }
    }

    private fun splitsSurrogate(text: String, index: Int): Boolean =
        index > 0 && index < text.length && text[index - 1].isHighSurrogate() && text[index].isLowSurrogate()

    fun cleanEnglish(paragraph: StudyParagraph): String {
        var cursor = 0
        return buildString {
            paragraph.targets.forEach { target ->
                require(target.englishStart >= cursor)
                verifySpan(paragraph.english, target.englishStart, target.englishEnd, target.key, target.english, false)
                append(paragraph.english, cursor, target.englishStart)
                append(target.english)
                cursor = target.englishEnd
            }
            append(paragraph.english, cursor, paragraph.english.length)
        }
    }

    fun spokenTextSha256(paragraph: StudyParagraph): String = sha256(cleanEnglish(paragraph).toByteArray(Charsets.UTF_8))
    fun articleId(document: StudyDocument): String {
        validate(document, strictPackage = false)
        return packedHash(listOf("story-identity-v1", document.paragraphs.size.toString()) + document.paragraphs.flatMap(::fields))
    }
    fun paragraphId(paragraph: StudyParagraph): String = packedHash(listOf("paragraph-identity-v1") + fields(paragraph))
    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun fields(paragraph: StudyParagraph): List<String> =
        listOf(paragraph.index.toString(), paragraph.english, paragraph.chinese, paragraph.targets.size.toString()) +
            paragraph.targets.flatMap { listOf(it.key, it.english, it.chinese, it.englishStart.toString(), it.englishEnd.toString(), it.chineseStart.toString(), it.chineseEnd.toString()) }

    private fun packedHash(fields: List<String>): String {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data -> fields.forEach {
            val bytes = it.toByteArray(Charsets.UTF_8)
            data.writeInt(bytes.size)
            data.write(bytes)
        } }
        return sha256(output.toByteArray())
    }
}
