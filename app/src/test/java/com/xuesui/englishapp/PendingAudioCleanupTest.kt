package com.xuesui.englishapp

import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PendingAudioCleanupTest {
    private val identity = "a".repeat(64)

    @Test fun failedRemovalSurvivesReopenAndRetries() = runBlocking {
        val root = Files.createTempDirectory("pending-audio").toFile()
        try {
            PendingAudioCleanup(root).enqueue(identity)
            val reopened = PendingAudioCleanup(root)
            assertEquals(1, drainPendingAudio(reopened, { false }, { error("media is busy") }))
            assertEquals(listOf(identity), reopened.pending())
            val removed = mutableListOf<String>()
            assertEquals(0, drainPendingAudio(reopened, { false }, { removed += it }))
            assertEquals(listOf(identity), removed)
            assertTrue(reopened.pending().isEmpty())
        } finally { root.deleteRecursively() }
    }

    @Test fun duplicateNotebookKeepsSharedAudioAndLaterLastDeleteRemovesIt() = runBlocking {
        val root = Files.createTempDirectory("shared-audio").toFile()
        try {
            val queue = PendingAudioCleanup(root)
            queue.enqueue(identity)
            var removed = 0
            drainPendingAudio(queue, { true }, { removed++ })
            assertEquals(0, removed)
            assertTrue(queue.pending().isEmpty())
            queue.enqueue(identity)
            queue.enqueue(identity)
            drainPendingAudio(queue, { false }, { removed++ })
            assertEquals(1, removed)
        } finally { root.deleteRecursively() }
    }

    @Test fun cancellationRetainsRequest() = runBlocking {
        val root = Files.createTempDirectory("cancel-audio").toFile()
        try {
            val queue = PendingAudioCleanup(root)
            queue.enqueue(identity)
            try {
                drainPendingAudio(queue, { throw CancellationException("cancel") }, { fail("must not remove") })
                fail("must propagate cancellation")
            } catch (_: CancellationException) { }
            assertEquals(listOf(identity), queue.pending())
        } finally { root.deleteRecursively() }
    }

    @Test fun rejectsPathsAndIgnoresUncommittedTemporaryRecord() {
        val root = Files.createTempDirectory("audio-path").toFile()
        try {
            val queue = PendingAudioCleanup(root)
            java.io.File(root, "$identity.tmp").writeText(identity)
            assertTrue(queue.pending().isEmpty())
            try { queue.enqueue("../outside"); fail("must reject") } catch (_: IllegalArgumentException) { }
            assertTrue(queue.pending().isEmpty())
        } finally { root.deleteRecursively() }
    }
}
