package com.xuesui.englishapp.media

import com.xuesui.englishapp.contracts.StudyIdentity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Opt-in only. Private Studio output is never a checked-in fixture or an assertion payload. */
class StudioPackageInteropTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun studioExportImportsIdempotentlyAndBuildsFullParagraphPlaylist() {
        // Do not inspect any package unless the manager explicitly selects this exact input.
        assumeTrue(
            "Studio interop was not explicitly enabled for the authorized package",
            System.getenv("SABER_STUDIO_INTEROP_PACKAGE") == AUTHORIZED_PACKAGE,
        )
        val source = File(AUTHORIZED_PACKAGE)
        assumeTrue("The authorized Studio package has not been provided", source.isFile)

        var phase = "first import"
        try {
            runBlocking {
                val root = temporary.newFolder("private-install")
                val store = MediaStore(root)
                val documents = FakeDocuments()
                var articleId: String? = null
                var lease: AudioLease? = null
                var checksCompleted = false
                try {
                    // Uses production ZIP/JSON/budget/hash/WAV checks, staging and atomic install.
                    val first = store.import(source.inputStream(), documents)
                    articleId = first.articleId
                    assertTrue("First import must create exactly one document", first.created && documents.imports == 1)
                    val received = requireNotNull(documents.getDocument(first.documentId))
                    StudyIdentity.validate(received)

                    phase = "installed manifest and document identities"
                    lease = store.acquire(first.documentId, documents)
                    val selected = lease.selection
                    val installed = PackageValidator().validateInstalled(File(root, "revisions/${selected.revision}"))
                    val manifest = installed.manifest
                    assertTrue("Gateway document must match the validated package", received == installed.document)
                    assertTrue("Article identity must match all boundaries", first.articleId == manifest.articleId && StudyIdentity.articleId(received) == manifest.articleId)
                    assertTrue("Paragraph counts must match all boundaries", first.paragraphCount == received.paragraphs.size && received.paragraphs.size == manifest.paragraphs.size)
                    received.paragraphs.zip(manifest.paragraphs).forEach { (paragraph, audio) ->
                        assertTrue("Paragraph identity mismatch", StudyIdentity.paragraphId(paragraph) == audio.paragraphId)
                        val clean = StudyIdentity.cleanEnglish(paragraph)
                        assertTrue("Clean spoken-text identity mismatch", StudyIdentity.sha256(clean.toByteArray(Charsets.UTF_8)) == audio.spokenHash)
                    }

                    phase = "complete ordered audio playlist"
                    assertTrue("Audio selection must retain the document", selected.documentId == first.documentId && selected.document == received)
                    assertTrue("Audio selection must cover every paragraph", selected.files.size == manifest.paragraphs.size && selected.frames.size == manifest.paragraphs.size)
                    manifest.paragraphs.forEachIndexed { index, audio ->
                        assertTrue("Installed audio ordering or frames mismatch", audio.index == index && selected.files[index] == File(installed.directory, audio.path) && selected.files[index].isFile && selected.frames[index] == audio.frames)
                    }
                    val queue = PlaybackQueue(selected.files.indices.toList())
                    val visited = mutableListOf<Int>()
                    while (!queue.completed) { visited += queue.paragraph; queue.ended() }
                    assertTrue("Full playback queue must visit all paragraphs once in order", visited == received.paragraphs.indices.toList() && !queue.desired)

                    phase = "duplicate import and preserved learning state"
                    documents.progress[first.documentId] = 37
                    val savedProgress = documents.progress.toMap()
                    val second = store.import(source.inputStream(), documents)
                    assertTrue("Duplicate import must reuse the document", !second.created && second.documentId == first.documentId && second.articleId == first.articleId && second.paragraphCount == first.paragraphCount)
                    assertTrue("Duplicate import must preserve learning state", documents.imports == 1 && documents.documents.size == 1 && documents.progress == savedProgress && documents.getDocument(first.documentId) == received)
                    assertTrue("Duplicate import must retain the complete installed playlist", selected.files.all(File::isFile))
                    checksCompleted = true
                } finally {
                    // Only the temporary production install is removed. The authorized ZIP is read-only.
                    if (checksCompleted) phase = "temporary install cleanup"
                    lease?.close()
                    articleId?.let { store.removeAudio(it) }
                }
            }
        } catch (failure: Throwable) {
            // Parser/gateway exceptions can contain target keys. Never attach their message/cause.
            throw AssertionError("Studio interop failed during $phase (${failure.javaClass.simpleName}); private content suppressed")
        }
    }

    private companion object {
        const val AUTHORIZED_PACKAGE = "D:/Codex_Project/Codex_EnglishApp/_manager/local/dual-end-interop/studio-smoke.saber.zip"
    }
}
