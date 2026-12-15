package com.xuesui.englishapp.media

import com.xuesui.englishapp.contracts.*
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class CommitStep { VALIDATED, INSTALLED, JOURNALED, DOCUMENT_COMMITTED, POINTER_COMMITTED }
internal data class AudioSelection(val documentId: String, val document: StudyDocument, val revision: String, val files: List<File>, val frames: List<Long>)

/** No DB access. The journal bridges the independently atomic document transaction and audio pointer. */
internal class MediaStore(
    val root: File,
    private val limits: PackageLimits = PackageLimits(),
    private val freeSpace: (File) -> Long = { it.usableSpace },
    private val syncDirectory: (File) -> Unit = {},
    private val fault: (CommitStep) -> Unit = {},
) {
    private val coordination = coordinators.getOrPut(root.absoluteFile.normalize().path) { Coordination() }
    private val staging = File(root, "staging")
    private val revisions = File(root, "revisions")
    private val journals = File(root, "journals")
    private val active = File(root, "active")
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableChanges = MutableStateFlow(0L)
    val changes = mutableChanges.asStateFlow()

    private suspend fun <T> exclusive(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        coordination.mutex.withLock {
            listOf(root, staging, revisions, journals, active).forEach { check(it.isDirectory || it.mkdirs()) { "无法创建媒体目录" } }
            RandomAccessFile(File(root, "store.lock"), "rw").use { file -> file.channel.lock().use { block() } }
        }
    }
    private fun validator(job: Job?) = PackageValidator(limits, freeSpace) { job?.ensureActive() }

    suspend fun import(input: java.io.InputStream, documents: StudyDocumentGateway): StudyPackageImportResult = input.use {
        exclusive {
            recoverLocked(documents)
            val stage = File(staging, UUID.randomUUID().toString()).also { check(it.mkdir()) }
            val payload = File(stage, "payload")
            var installed: File? = null
            var journal: File? = null
            try {
                check(payload.mkdir()) { "无法创建导入暂存目录" }
                val validator = validator(currentCoroutineContext()[Job])
                val archive = File(stage, "package.zip")
                validator.copyArchive(input, archive)
                val validated = validator.validate(archive, payload)
                fault(CommitStep.VALIDATED); currentCoroutineContext().ensureActive()
                val revision = File(revisions, validated.revision)
                if (revision.exists()) validator.validateInstalled(revision) else {
                    syncDirectory(File(payload, "audio")); syncDirectory(payload)
                    Files.move(payload.toPath(), revision.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    syncDirectory(revisions); installed = revision
                }
                fault(CommitStep.INSTALLED); currentCoroutineContext().ensureActive()
                journal = File(journals, validated.revision)
                atomicWrite(journal, "${validated.manifest.articleId}\n${validated.revision}\n".toByteArray())
                fault(CommitStep.JOURNALED)
                commit(journal, validated.copy(directory = revision), documents)
            } finally {
                withContext(NonCancellable) {
                    deleteOwned(stage, staging)
                    // After a durable journal exists, recovery owns the revision, including cancellation.
                    installed?.let { if (journal?.exists() != true && !isActive(it.name)) deleteOwned(it, revisions) }
                }
            }
        }
    }

    suspend fun recover(documents: StudyDocumentGateway) = exclusive { recoverLocked(documents) }

    private suspend fun recoverLocked(documents: StudyDocumentGateway) {
        staging.listFiles().orEmpty().forEach { deleteOwned(it, staging) }
        journals.listFiles().orEmpty().filter { it.name.endsWith(".tmp") }.forEach { deleteOwned(it, journals) }
        journals.listFiles().orEmpty().sortedBy { it.name }.forEach { journal ->
            val (article, revision) = readJournal(journal)
            val validated = validator(currentCoroutineContext()[Job]).validateInstalled(File(revisions, revision))
            require(validated.manifest.articleId == article && validated.revision == revision) { "导入恢复记录与内容不匹配；原音频仍保留" }
            commit(journal, validated, documents)
        }
        cleanupLocked()
    }

    private suspend fun commit(journal: File, packageData: ValidatedPackage, documents: StudyDocumentGateway): StudyPackageImportResult {
        val articleId = packageData.manifest.articleId
        val existing = documents.findByArticleId(articleId)
        val binding = existing ?: documents.importDocument(packageData.document, originalName(packageData.document.title))
        require(binding.articleId == articleId && binding.documentId.isNotBlank()) { "文档 gateway 返回的身份无效" }
        fault(CommitStep.DOCUMENT_COMMITTED)
        atomicWrite(File(active, articleId), "${packageData.revision}\n".toByteArray())
        fault(CommitStep.POINTER_COMMITTED)
        check(journal.delete()) { "无法结束导入恢复记录" }; syncDirectory(journals)
        mutableChanges.value++
        cleanupLocked()
        return StudyPackageImportResult(binding.documentId, articleId, existing == null && binding.created, packageData.document.paragraphs.size)
    }

    suspend fun acquire(documentId: String, documents: StudyDocumentGateway): AudioLease {
        // Cancellation can discard the return value of withContext after pinning.
        var pending: AudioLease? = null
        try {
            return exclusive {
                val document = documents.getDocument(documentId) ?: error("文章已不存在")
                val article = StudyIdentity.articleId(document)
                val pointer = File(active, article)
                check(pointer.isFile && pointer.length() in 64..66) { MISSING_AUDIO }
                val revision = pointer.readText().trim().also(::requireHash)
                val context = currentCoroutineContext()
                val audio = PlaybackRevision.open(File(revisions, revision), documentId, document, article, limits) {
                    context.ensureActive()
                }
                context.ensureActive()
                pin(audio).also { pending = it }
            }
        } catch (failure: Throwable) {
            pending?.close()
            throw failure
        }
    }

    private fun pin(audio: PlaybackRevision): AudioLease {
        val revision = audio.selection.revision
        synchronized(coordination.pins) { coordination.pins[revision] = (coordination.pins[revision] ?: 0) + 1 }
        return AudioLease(audio) {
            synchronized(coordination.pins) {
                val next = (coordination.pins[revision] ?: 1) - 1
                if (next == 0) coordination.pins.remove(revision) else coordination.pins[revision] = next
            }
            cleanupScope.launch { runCatching { exclusive { cleanupLocked() } } }
        }
    }

    /** Explicit audio removal only. A playing revision remains pinned until ExoPlayer.release(). */
    suspend fun removeAudio(articleId: String) = exclusive {
        requireHash(articleId)
        // A pending import must not silently undo an explicit removal later.
        check(journals.listFiles().orEmpty().none { !it.name.endsWith(".tmp") && readJournal(it).first == articleId }) { "请先完成待恢复导入后再删除音频" }
        File(active, articleId).let { if (it.exists()) check(it.delete()) }
        syncDirectory(active); mutableChanges.value++; cleanupLocked()
    }

    private fun cleanupLocked() {
        val keep = active.listFiles().orEmpty().filter { !it.name.endsWith(".tmp") }.map { it.readText().trim().also(::requireHash) }.toMutableSet()
        journals.listFiles().orEmpty().filter { !it.name.endsWith(".tmp") }.forEach { keep += readJournal(it).second }
        synchronized(coordination.pins) { keep += coordination.pins.keys }
        revisions.listFiles().orEmpty().filter { it.name !in keep }.forEach { deleteOwned(it, revisions) }
        active.listFiles().orEmpty().filter { it.name.endsWith(".tmp") }.forEach { deleteOwned(it, active) }
    }

    private fun isActive(revision: String) = active.listFiles().orEmpty().any { it.isFile && it.readText().trim() == revision }
    private fun readJournal(file: File): Pair<String, String> {
        require(file.length() <= 256) { "恢复记录过大" }
        val lines = file.readLines(); require(lines.size == 2) { "恢复记录损坏" }
        lines.forEach(::requireHash); return lines[0] to lines[1]
    }
    private fun atomicWrite(file: File, bytes: ByteArray) {
        val temp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(temp).use { it.write(bytes); it.fd.sync() }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        syncDirectory(requireNotNull(file.parentFile))
    }
    private fun deleteOwned(file: File, parent: File) {
        require(file.canonicalPath.startsWith(parent.canonicalPath + File.separator)) { "拒绝删除媒体范围外路径" }
        check(!file.exists() || file.deleteRecursively()) { "无法清理本次媒体临时文件" }
    }
    private fun requireHash(value: String) { require(Regex("[0-9a-f]{64}").matches(value)) { "媒体索引无效" } }
    private fun originalName(title: String) = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").take(120).ifBlank { "study" } + ".docx"

    companion object {
        const val MISSING_AUDIO = "请从电脑导入学习包"
        private class Coordination { val mutex = Mutex(); val pins = hashMapOf<String, Int>() }
        private val coordinators = ConcurrentHashMap<String, Coordination>()
    }
}
