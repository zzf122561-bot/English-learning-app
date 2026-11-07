package com.xuesui.englishapp

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException

/** Small, retryable host journal. It contains public article identities, never learning data. */
internal class PendingAudioCleanup(private val directory: File) {
    fun enqueue(articleId: String) {
        require(articleId.matches(Regex("[0-9a-f]{64}"))) { "Invalid article identity" }
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create audio cleanup journal" }
        val pending = File(directory, "$articleId.pending")
        val temporary = File(directory, "$articleId.tmp")
        FileOutputStream(temporary).use { it.write(articleId.toByteArray(Charsets.US_ASCII)); it.fd.sync() }
        Files.move(temporary.toPath(), pending.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    fun pending(): List<String> = directory.listFiles().orEmpty()
        .filter { it.isFile && it.name.matches(Regex("[0-9a-f]{64}\\.pending")) }
        .map { it.name.removeSuffix(".pending") }.sorted()

    fun complete(articleId: String) {
        require(articleId.matches(Regex("[0-9a-f]{64}")))
        Files.deleteIfExists(File(directory, "$articleId.pending").toPath())
    }
}

internal suspend fun drainPendingAudio(
    queue: PendingAudioCleanup,
    hasDocument: suspend (String) -> Boolean,
    removeAudio: suspend (String) -> Unit,
): Int {
    var failed = 0
    for (articleId in queue.pending()) {
        try {
            // Legacy duplicate notebooks may share one content identity and audio revision.
            if (!hasDocument(articleId)) removeAudio(articleId)
            queue.complete(articleId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed++ // Keep the durable request for the next launch/import/deletion.
        }
    }
    return failed
}
