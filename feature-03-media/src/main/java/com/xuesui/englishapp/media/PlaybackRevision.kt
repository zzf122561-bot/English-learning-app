package com.xuesui.englishapp.media

import com.xuesui.englishapp.contracts.StudyDocument
import com.xuesui.englishapp.contracts.StudyIdentity
import java.io.Closeable
import java.io.File
import kotlinx.coroutines.CancellationException

/** The active pointer may move. A queue stays bound to the exact manifest it acquired. */
internal class PlaybackRevision private constructor(
    val selection: AudioSelection,
    private val directory: File,
    private val manifest: PackageManifest,
    private val limits: PackageLimits,
) {
    private val entries = manifest.files.associateBy { it.path }

    companion object {
        private fun manifestBytes(directory: File, limits: PackageLimits): ByteArray {
            val file = File(directory, "manifest.json")
            require(file.length() in 1..limits.manifest) { "音频清单缺失或超限" }
            return file.readBytes().also {
                require(StudyIdentity.sha256(it) == directory.name) { "音频版本不匹配" }
            }
        }

        fun open(directory: File, documentId: String, document: StudyDocument, article: String,
                 limits: PackageLimits, checkpoint: () -> Unit): PlaybackRevision {
            checkpoint()
            val manifest = PackageFormat.manifest(manifestBytes(directory, limits))
            require(manifest.articleId == article && manifest.paragraphs.size == document.paragraphs.size) {
                "音频与文章不匹配；${MediaStore.MISSING_AUDIO}"
            }
            val selection = AudioSelection(documentId, document, directory.name,
                manifest.paragraphs.map { File(directory, it.path) }, manifest.paragraphs.map { it.frames })
            return PlaybackRevision(selection, directory, manifest, limits)
        }
    }

    fun bind(index: Int, checkpoint: () -> Unit): PackageFile {
        checkpoint()
        val p = manifest.paragraphs[index]
        val paragraph = selection.document.paragraphs[index]
        require(p.paragraphId == StudyIdentity.paragraphId(paragraph) &&
            p.spokenHash == StudyIdentity.spokenTextSha256(paragraph)) { "段落与音频不匹配" }
        val expected = entries.getValue(p.path)
        val file = selection.files[index]
        require(expected.bytes in 1..limits.audio && file.length() == expected.bytes) { "音频缺失或大小不匹配" }
        checkpoint()
        return expected
    }

    fun verify(index: Int, prepared: PackageFile?, checkpoint: () -> Unit): File {
        checkpoint()
        manifestBytes(directory, limits)
        val expected = prepared ?: bind(index, checkpoint)
        val file = selection.files[index]
        require(file.length() == expected.bytes) { "音频大小不匹配" }
        require(WaveValidator.frames(file, checkpoint) == manifest.paragraphs[index].frames) { "WAV 帧数不匹配" }
        val actual = hashFile(file, checkpoint, expected.bytes)
        require(actual.bytes == expected.bytes && actual.sha256 == expected.sha256) { "音频校验失败" }
        checkpoint()
        return file
    }
}

/** A loader racing release must finish before the last revision reference is dropped. */
internal class AudioLease(private val audio: PlaybackRevision, private val release: () -> Unit) : Closeable {
    val selection get() = audio.selection
    @Volatile private var closed = false
    private var readers = 0
    private var prepared: Pair<Int, PackageFile>? = null

    private inline fun <T> reading(block: () -> T): T {
        synchronized(this) {
            if (closed) throw CancellationException("播放已切换")
            readers++
        }
        try {
            return block()
        } finally {
            if (synchronized(this) { --readers == 0 && closed }) release()
        }
    }

    private fun checkActive() {
        if (closed || Thread.currentThread().isInterrupted) throw CancellationException("播放已切换")
    }

    // Only immutable paragraph binding is reusable. Never cache a successful file hash.
    fun prepareNext(index: Int, checkpoint: () -> Unit) = reading {
        val entry = audio.bind(index) { checkActive(); checkpoint() }
        // Warm only the container headers. The loader always checks the bytes again.
        require(WaveValidator.frames(selection.files[index]) { checkActive(); checkpoint() } == selection.frames[index])
        synchronized(this) {
            checkActive()
            checkpoint()
            prepared = index to entry
        }
    }

    fun verify(index: Int, checkpoint: () -> Unit = {}): File = reading {
        val entry = synchronized(this) { prepared?.takeIf { it.first == index }?.second }
        audio.verify(index, entry) { checkActive(); checkpoint() }
    }

    fun <T> openVerified(index: Int, open: (File) -> T): T = reading {
        open(verify(index))
    }

    override fun close() {
        val last = synchronized(this) {
            if (closed) return
            closed = true
            readers == 0
        }
        if (last) release()
    }
}
