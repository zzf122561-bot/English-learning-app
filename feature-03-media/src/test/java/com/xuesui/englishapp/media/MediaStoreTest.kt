package com.xuesui.englishapp.media

import com.xuesui.englishapp.contracts.*
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MediaStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private class Crash : RuntimeException("Synthetic interruption")
    @Test fun duplicateAndTitleChangeReuseIdAndLearningProgress() = runBlocking {
        val store = MediaStore(temp.newFolder()); val gateway = FakeDocuments()
        val first = store.import(PackageFixtures.zip().inputStream(), gateway)
        gateway.progress[first.documentId] = 42
        val second = store.import(PackageFixtures.zip(PackageFixtures.files(title = "Renamed")).inputStream(), gateway)
        assertEquals(first.documentId, second.documentId); assertFalse(second.created)
        assertEquals(1, gateway.imports); assertEquals(42, gateway.progress[first.documentId]); assertEquals("Synthetic", gateway.documents[first.documentId]?.title)
    }
    @Test fun changedBodyCreatesNewDocument() = runBlocking {
        val store = MediaStore(temp.newFolder()); val gateway = FakeDocuments()
        val first = store.import(PackageFixtures.zip().inputStream(), gateway)
        val second = store.import(PackageFixtures.zip(PackageFixtures.files(count = 1)).inputStream(), gateway)
        assertNotEquals(first.documentId, second.documentId); assertEquals(2, gateway.imports)
    }
    @Test fun invalidPackageNeverCallsGatewayAndCleansStaging() = runBlocking {
        val root = temp.newFolder(); val store = MediaStore(root); val gateway = FakeDocuments()
        try { store.import(PackageFixtures.zip(PackageFixtures.files().also { it.remove("original.docx") }).inputStream(), gateway); fail() } catch (expected: Exception) {}
        assertEquals(0, gateway.imports); assertTrue(File(root, "staging").listFiles().isNullOrEmpty()); assertTrue(File(root, "active").listFiles().isNullOrEmpty())
    }
    @Test fun failureBeforeJournalPreservesOldPointer() = runBlocking {
        val root = temp.newFolder(); val gateway = FakeDocuments(); val store = MediaStore(root)
        val first = store.import(PackageFixtures.zip().inputStream(), gateway)
        val old = File(root, "active/${first.articleId}").readText()
        val failing = MediaStore(root, fault = { if (it == CommitStep.INSTALLED) throw Crash() })
        try { failing.import(PackageFixtures.zip(PackageFixtures.files(sample = 12)).inputStream(), gateway); fail() } catch (expected: Crash) {}
        assertEquals(old, File(root, "active/${first.articleId}").readText()); assertEquals(1, File(root, "revisions").listFiles()!!.size)
    }
    @Test fun updateFailureAfterDocumentResolutionPreservesOldPointerUntilRecovery() = runBlocking {
        val root = temp.newFolder(); val gateway = FakeDocuments(); val store = MediaStore(root)
        val first = store.import(PackageFixtures.zip().inputStream(), gateway)
        val pointer = File(root, "active/${first.articleId}"); val old = pointer.readText()
        try { MediaStore(root, fault = { if (it == CommitStep.DOCUMENT_COMMITTED) throw Crash() })
            .import(PackageFixtures.zip(PackageFixtures.files(sample = 77)).inputStream(), gateway); fail() } catch (expected: Crash) {}
        assertEquals(old, pointer.readText()); assertEquals(1, gateway.imports)
        store.recover(gateway); assertNotEquals(old, pointer.readText()); assertEquals(1, gateway.imports)
    }
    @Test fun recoveryAfterJournalReplaysVerifiedData() = recoverAt(CommitStep.JOURNALED)
    @Test fun recoveryAfterDocumentCommitIsIdempotent() = recoverAt(CommitStep.DOCUMENT_COMMITTED)
    @Test fun recoveryAfterPointerCommitIsIdempotent() = recoverAt(CommitStep.POINTER_COMMITTED)
    private fun recoverAt(step: CommitStep) = runBlocking {
        val root = temp.newFolder(); val gateway = FakeDocuments()
        try { MediaStore(root, fault = { if (it == step) throw Crash() }).import(PackageFixtures.zip().inputStream(), gateway); fail() } catch (expected: Crash) {}
        val resumed = MediaStore(root); resumed.recover(gateway); resumed.recover(gateway)
        assertEquals(1, gateway.imports); assertTrue(File(root, "journals").listFiles().isNullOrEmpty())
        val lease = resumed.acquire("document-1", gateway)
        assertTrue(lease.selection.files.all(File::isFile)); lease.close()
    }
    @Test fun newAudioDoesNotDeletePlayingOldRevision() = runBlocking {
        val root = temp.newFolder(); val store = MediaStore(root); val gateway = FakeDocuments()
        val first = store.import(PackageFixtures.zip().inputStream(), gateway)
        val old = store.acquire(first.documentId, gateway); val oldDir = File(root, "revisions/${old.selection.revision}")
        val second = store.import(PackageFixtures.zip(PackageFixtures.files(sample = 6)).inputStream(), gateway)
        val current = store.acquire(second.documentId, gateway)
        assertNotEquals(old.selection.revision, current.selection.revision); assertTrue(old.selection.files.all(File::isFile))
        old.close(); old.close(); store.recover(gateway)
        assertFalse(oldDir.exists()); assertTrue(current.selection.files.all(File::isFile)); current.close()
    }
    @Test fun explicitRemovalKeepsPlayingFileUntilRelease() = runBlocking {
        val store = MediaStore(temp.newFolder()); val gateway = FakeDocuments()
        val result = store.import(PackageFixtures.zip().inputStream(), gateway); val lease = store.acquire(result.documentId, gateway)
        store.removeAudio(result.articleId); assertTrue(lease.selection.files.all(File::exists)); assertEquals(1, gateway.documents.size)
        try { store.acquire(result.documentId, gateway); fail() } catch (expected: IllegalStateException) { assertEquals(MediaStore.MISSING_AUDIO, expected.message) }
        lease.close(); store.recover(gateway); assertFalse(lease.selection.files[0].exists())
    }
    @Test fun concurrentImportsSerializeAndDoNotDuplicateLearningIds() = runBlocking {
        val store = MediaStore(temp.newFolder()); val gateway = FakeDocuments()
        val results = (0 until 6).map { async(Dispatchers.Default) { store.import(PackageFixtures.zip(PackageFixtures.files(sample = it)).inputStream(), gateway) } }.awaitAll()
        assertEquals(1, results.map { it.documentId }.toSet().size); assertEquals(1, gateway.imports)
        store.acquire(results.first().documentId, gateway).close()
    }
    @Test fun gatewayFailureRetainsJournalAndOldSuccessAudio() = runBlocking {
        val root = temp.newFolder(); val gateway = FakeDocuments(); val store = MediaStore(root)
        val first = store.import(PackageFixtures.zip().inputStream(), gateway); val pointer = File(root, "active/${first.articleId}").readText()
        gateway.failImport = true
        try { store.import(PackageFixtures.zip(PackageFixtures.files(count = 1)).inputStream(), gateway); fail() } catch (expected: IllegalStateException) {}
        assertEquals(pointer, File(root, "active/${first.articleId}").readText()); assertEquals(1, gateway.imports)
        assertEquals(1, File(root, "journals").listFiles()!!.size)
        gateway.failImport = false; store.recover(gateway); assertEquals(2, gateway.imports)
    }
    @Test fun corruptedRecoveryNeverPublishesOrCallsGateway() = runBlocking {
        val root = temp.newFolder(); val gateway = FakeDocuments()
        try { MediaStore(root, fault = { if (it == CommitStep.JOURNALED) throw Crash() }).import(PackageFixtures.zip().inputStream(), gateway) } catch (expected: Crash) {}
        File(File(root, "revisions").listFiles()!!.single(), "audio/000001.wav").writeBytes(byteArrayOf(1))
        try { MediaStore(root).recover(gateway); fail() } catch (expected: Exception) {}
        assertEquals(0, gateway.imports); assertTrue(File(root, "active").listFiles().isNullOrEmpty()); assertEquals(1, File(root, "journals").listFiles()!!.size)
    }
    @Test fun orphanedStagingAndUnjournaledRevisionCleanedOnRecovery() = runBlocking {
        val root = temp.newFolder(); val stage = File(root, "staging/partial/audio").also { it.mkdirs() }; File(stage, "half.wav").writeBytes(byteArrayOf(1))
        File(root, "revisions/${"f".repeat(64)}").mkdirs()
        MediaStore(root).recover(FakeDocuments())
        assertTrue(File(root, "staging").listFiles().isNullOrEmpty()); assertTrue(File(root, "revisions").listFiles().isNullOrEmpty())
    }
    @Test fun cancellationDuringInputClosesAndCleansWithoutPublishing() = runBlocking {
        val root = temp.newFolder(); var closed = false
        val input = object : java.io.InputStream() {
            override fun read(): Int = throw CancellationException("Synthetic cancellation")
            override fun close() { closed = true }
        }
        val gateway = FakeDocuments()
        try { MediaStore(root).import(input, gateway); fail() } catch (expected: CancellationException) {}
        assertTrue(closed); assertEquals(0, gateway.imports); assertTrue(File(root, "staging").listFiles().isNullOrEmpty())
    }
    @Test fun actualJobCancellationDuringStreamingHonorsCheckpoint() = runBlocking {
        val root = temp.newFolder(); val gateway = FakeDocuments(); var closed = false
        lateinit var job: Job
        val input = object : ByteArrayInputStream(PackageFixtures.zip()) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int { job.cancel(); return super.read(buffer, offset, length) }
            override fun close() { closed = true; super.close() }
        }
        job = launch(start = CoroutineStart.LAZY) { MediaStore(root).import(input, gateway) }
        job.start(); job.join()
        assertTrue(job.isCancelled); assertTrue(closed); assertEquals(0, gateway.imports); assertTrue(File(root, "staging").listFiles().isNullOrEmpty())
    }
    @Test fun cancellationAfterDocumentTransactionRecoversSameId() = runBlocking {
        val root = temp.newFolder(); val gateway = FakeDocuments()
        try { MediaStore(root, fault = { if (it == CommitStep.DOCUMENT_COMMITTED) throw CancellationException() }).import(PackageFixtures.zip().inputStream(), gateway); fail() } catch (expected: CancellationException) {}
        assertEquals(1, gateway.imports); MediaStore(root).recover(gateway); assertEquals(1, gateway.imports)
    }
    @Test fun inputIoFailureAndClosedOnSuccess() = runBlocking {
        val root = temp.newFolder(); val store = MediaStore(root); val gateway = FakeDocuments()
        val broken = object : java.io.InputStream() { override fun read(): Int = throw IOException("Synthetic IO failure") }
        try { store.import(broken, gateway); fail() } catch (expected: IOException) {}
        var closed = false
        val input = object : ByteArrayInputStream(PackageFixtures.zip()) { override fun close() { closed = true; super.close() } }
        store.import(input, gateway); assertTrue(closed)
    }
    @Test fun duplicateDoesNotAccumulateInactiveAudio() = runBlocking {
        val root = temp.newFolder(); val store = MediaStore(root); val gateway = FakeDocuments()
        repeat(3) { store.import(PackageFixtures.zip().inputStream(), gateway) }
        assertEquals(1, File(root, "revisions").listFiles()!!.size); assertTrue(File(root, "journals").listFiles().isNullOrEmpty())
    }
}
