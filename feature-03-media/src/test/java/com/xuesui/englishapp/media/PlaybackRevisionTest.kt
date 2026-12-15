package com.xuesui.englishapp.media

import com.xuesui.englishapp.contracts.StudyDocumentGateway
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlaybackRevisionTest {
    @get:Rule val temp = TemporaryFolder()
    private val documents = FakeDocuments()

    @Test fun onlyRequestedAudioIsRequiredAndLaterDamageIsNotCached() = runBlocking {
        val store = MediaStore(temp.newFolder())
        val id = store.import(PackageFixtures.zip(PackageFixtures.files(count = 118)).inputStream(), documents).documentId
        store.acquire(id, documents).use { lease ->
            val last = lease.selection.files.last()
            lease.prepareNext(117) {}
            lease.verify(117)
            last.writeBytes(PackageFixtures.wave(sample = 1))
            assertEquals(lease.selection.files[0], lease.verify(0))
            var supplied = false
            assertThrows(IllegalArgumentException::class.java) { lease.openVerified(117) { supplied = true } }
            assertFalse(supplied)
            last.writeBytes(PackageFixtures.wave().apply { this[22] = 2 })
            val error = assertThrows(IllegalArgumentException::class.java) { lease.verify(117) }
            assertTrue(error.message!!.contains("PCM16"))
            assertTrue(last.delete())
            assertThrows(IllegalArgumentException::class.java) { lease.verify(117) }
        }
        store.acquire(id, documents).use { assertTrue(it.verify(57).isFile) }
    }

    @Test fun versionCheckedAtAcquireAndAgainAfterPrefetch() = runBlocking {
        val store = MediaStore(temp.newFolder())
        val id = store.import(PackageFixtures.zip().inputStream(), documents).documentId
        store.acquire(id, documents).use {
            it.prepareNext(1) {}
            File(store.root, "revisions/${it.selection.revision}/manifest.json").appendText(" ")
            assertThrows(IllegalArgumentException::class.java) { it.verify(1) }
        }
        try { store.acquire(id, documents).close(); fail() } catch (_: IllegalArgumentException) {}
    }

    @Test fun validRevisionForWrongArticleRejected() = runBlocking {
        val store = MediaStore(temp.newFolder())
        val a = store.import(PackageFixtures.zip().inputStream(), documents)
        val b = store.import(PackageFixtures.zip(PackageFixtures.files(count = 3)).inputStream(), documents)
        val pointer = File(store.root, "active/${a.articleId}")
        pointer.writeText(File(store.root, "active/${b.articleId}").readText())
        try { store.acquire(a.documentId, documents).close(); fail() } catch (_: IllegalArgumentException) {}
    }

    @Test fun replacementWhileOpeningRetainsOldFilesUntilReaderExits() = runBlocking {
        val store = MediaStore(temp.newFolder())
        val id = store.import(PackageFixtures.zip().inputStream(), documents).documentId
        val old = store.acquire(id, documents)
        val started = CompletableDeferred<Unit>()
        val finish = CountDownLatch(1)
        val reading = async(Dispatchers.IO) {
            old.openVerified(1) { file ->
                started.complete(Unit)
                check(finish.await(15, TimeUnit.SECONDS))
                assertArrayEquals(PackageFixtures.wave(), file.readBytes())
            }
        }
        try {
            withTimeout(5000) { started.await() }
            old.close()
            store.import(PackageFixtures.zip(PackageFixtures.files(sample = 2)).inputStream(), documents)
            store.acquire(id, documents).use {
                assertNotEquals(old.selection.revision, it.selection.revision)
                assertArrayEquals(PackageFixtures.wave(sample = 2), it.verify(1).readBytes())
            }
            assertTrue(old.selection.files[1].isFile)
        } finally { finish.countDown() }
        reading.await()
        store.recover(documents)
        assertFalse(old.selection.files[1].exists())
    }

    @Test fun rapidSwitchCancelsAcquisitionAndReaderAndLeavesNoPins() = runBlocking {
        val store = MediaStore(temp.newFolder())
        val result = store.import(PackageFixtures.zip().inputStream(), documents)
        val entered = CompletableDeferred<Unit>()
        val slow = object : StudyDocumentGateway by documents {
            override suspend fun getDocument(documentId: String): Nothing {
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        val stale = launch { store.acquire(result.documentId, slow).close() }
        entered.await()
        stale.cancelAndJoin()
        val lease = store.acquire(result.documentId, documents)
        val fence = SelectionFence()
        val jobs = (0 until 30).map { turn ->
            val ticket = fence.next()
            launch(start = CoroutineStart.UNDISPATCHED) {
                withContext(Dispatchers.IO) {
                    lease.prepareNext(turn % 2) { ensureActive() }
                    lease.verify(turn % 2) { ensureActive() }
                }
                if (fence.accepts(ticket)) assertEquals(29, turn)
            }.also { if (turn < 29) it.cancel() }
        }
        jobs.joinAll()
        assertTrue(jobs.last().isCompleted && !jobs.last().isCancelled)
        assertThrows(CancellationException::class.java) {
            var calls = 0
            lease.verify(0) { if (++calls == 6) throw CancellationException("cancelled") }
        }
        lease.close()
        assertThrows(CancellationException::class.java) { lease.verify(1) }
        store.removeAudio(result.articleId)
        assertFalse(lease.selection.files[0].exists())
    }
}
