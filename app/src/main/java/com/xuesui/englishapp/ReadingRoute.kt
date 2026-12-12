package com.xuesui.englishapp

/** Host-only navigation data. Never serialise entire articles into the Activity state Bundle. */
internal enum class ReadingScope { FULL, PARAGRAPH, SENTENCE }

internal data class ReadingRoute(
    val requestId: String,
    val title: String,
    val englishParagraphs: List<String>,
    val scope: ReadingScope,
    val paragraphIndex: Int?,
    val sentenceText: String?,
)

/** A delayed close from an old screen cannot dismiss a newer reading request. */
internal fun closeReadingRoute(current: ReadingRoute?, closingRequestId: String): ReadingRoute? =
    if (current?.requestId == closingRequestId) null else current

internal fun hasReadingText(paragraphs: List<String>, index: Int?): Boolean =
    if (index == null) paragraphs.any { it.isNotBlank() }
    else paragraphs.getOrNull(index)?.isNotBlank() == true

internal fun createReadingRoute(
    requestId: String,
    title: String,
    englishParagraphs: List<String>,
    paragraphIndex: Int?,
    sentenceText: String?,
): ReadingRoute? {
    if (requestId.isBlank() || !hasReadingText(englishParagraphs, paragraphIndex)) return null
    if (paragraphIndex == null && sentenceText != null) return null
    if (sentenceText != null && (sentenceText.isBlank() || !englishParagraphs[paragraphIndex!!].contains(sentenceText))) return null
    val scope = when {
        sentenceText != null -> ReadingScope.SENTENCE
        paragraphIndex != null -> ReadingScope.PARAGRAPH
        else -> ReadingScope.FULL
    }
    return ReadingRoute(requestId, title, englishParagraphs.toList(), scope, paragraphIndex, sentenceText)
}
