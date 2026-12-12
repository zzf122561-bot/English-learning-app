package com.xuesui.englishapp

import java.nio.ByteBuffer
import java.security.MessageDigest

private fun validDocumentId(id: String): Boolean =
    id.isNotBlank() && id.length <= 1024 && '\u0000' !in id

/** A row only needs its own text to show a play button; hashing an entire article stalls scrolling. */
internal fun canPlayReadingSelection(documentId: String, paragraphs: List<String>, index: Int?): Boolean =
    validDocumentId(documentId) && hasReadingText(paragraphs, index)

/** Host-only selection validation; has no model or generation runtime dependency. */
internal data class PlaybackReadingRequest(
    val requestId: String,
    val title: String,
    val englishParagraphs: List<String>,
    val scope: ReadingScope,
    val paragraphIndex: Int?,
    val sentenceText: String?,
)

/** Stable across recomposition/rotation. Only a digest, never article text, enters the request ID.
 * Audio retention identity remains the module's document + logical range, not this content ID. */
internal fun createInlineReadingRequest(
    documentId: String,
    title: String,
    paragraphs: List<String>,
    paragraphIndex: Int?,
    sentenceText: String?,
): PlaybackReadingRequest? {
    if (!validDocumentId(documentId)) return null
    val route = createReadingRoute("inline", title, paragraphs, paragraphIndex, sentenceText) ?: return null
    val digest = MessageDigest.getInstance("SHA-256")
    // Length framing distinguishes paragraph boundaries and literal delimiters in user text.
    fun add(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        digest.update(ByteBuffer.allocate(4).putInt(bytes.size).array())
        digest.update(bytes)
    }
    add("inline-reading-v1")
    add(documentId)
    add(route.scope.name)
    add(paragraphIndex?.toString().orEmpty())
    add(sentenceText.orEmpty())
    add(route.englishParagraphs.size.toString())
    route.englishParagraphs.forEach(::add)
    val id = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    return PlaybackReadingRequest(
        requestId = "inline-$id",
        title = title,
        englishParagraphs = route.englishParagraphs,
        scope = when (route.scope) {
            ReadingScope.FULL -> ReadingScope.FULL
            ReadingScope.PARAGRAPH -> ReadingScope.PARAGRAPH
            ReadingScope.SENTENCE -> ReadingScope.SENTENCE
        },
        paragraphIndex = paragraphIndex,
        sentenceText = sentenceText,
    )
}

/** Direct playback has no selected-sentence state and cannot silently widen a bad index. */
internal fun createPlaybackReadingRequest(
    documentId: String,
    title: String,
    paragraphs: List<String>,
    paragraphIndex: Int?,
): PlaybackReadingRequest? = createInlineReadingRequest(
    documentId, title, paragraphs, paragraphIndex, sentenceText = null,
)
