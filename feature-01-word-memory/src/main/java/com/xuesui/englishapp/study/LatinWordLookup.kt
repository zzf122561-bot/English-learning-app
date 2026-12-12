package com.xuesui.englishapp.study

internal fun findLatinWordAtOffset(text: String, offset: Int): String? {
    if (offset !in text.indices) return null

    val characters = text.codePointCharacters()
    val touchedIndex = characters.indexOfFirst { offset in it.start until it.end }
    if (touchedIndex < 0 || !characters.isWordCharacter(touchedIndex)) return null

    var first = touchedIndex
    while (first > 0 && characters.isWordCharacter(first - 1)) first--
    var last = touchedIndex
    while (last < characters.lastIndex && characters.isWordCharacter(last + 1)) last++

    return text.substring(characters[first].start, characters[last].end)
}

internal fun lookupChoices(text: String): List<String> {
    val characters = text.codePointCharacters()
    val words = linkedSetOf<String>()
    var index = 0
    while (index < characters.size) {
        if (!characters.isWordCharacter(index)) {
            index++
            continue
        }
        val start = characters[index].start
        do { index++ } while (index < characters.size && characters.isWordCharacter(index))
        words.add(text.substring(start, characters[index - 1].end))
    }
    return words.toList()
}

private fun String.codePointCharacters() = buildList {
    var start = 0
    while (start < this@codePointCharacters.length) {
        val point = this@codePointCharacters.codePointAt(start)
        val end = start + Character.charCount(point)
        add(CodePointCharacter(start, end, point))
        start = end
    }
}

private data class CodePointCharacter(
    val start: Int,
    val end: Int,
    val codePoint: Int,
)

private fun List<CodePointCharacter>.isWordCharacter(index: Int): Boolean {
    val codePoint = this[index].codePoint
    if (codePoint.isLatinLetter()) return true
    if (codePoint !in WORD_CONNECTORS) return false
    return getOrNull(index - 1)?.codePoint?.isLatinLetter() == true &&
        getOrNull(index + 1)?.codePoint?.isLatinLetter() == true
}

private fun Int.isLatinLetter(): Boolean =
    Character.isLetter(this) && Character.UnicodeScript.of(this) == Character.UnicodeScript.LATIN

private val WORD_CONNECTORS = setOf('\''.code, '’'.code, '-'.code)
