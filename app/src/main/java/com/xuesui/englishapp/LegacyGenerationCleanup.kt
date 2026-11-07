package com.xuesui.englishapp

import java.io.File
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** The user explicitly chose to retire only this official App's generated content. */
internal object LegacyGenerationCleanup {
    private const val MARKER = "generation-retired-v2.done"

    @Synchronized
    fun run(noBackupRoot: File, journalRoot: File) {
        val root = noBackupRoot.canonicalFile.toPath()
        val target = root.resolve("model-probe-v1").normalize()
        require(target.parent == root && target.fileName.toString() == "model-probe-v1")
        require(journalRoot.canonicalFile.toPath() != target)
        val marker = File(journalRoot, MARKER)
        if (marker.isFile && !Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return
        // Default walkFileTree does not follow links. Only this allowlisted tree is visited.
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            Files.walkFileTree(target, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    require(file.normalize().startsWith(target))
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
                }
                override fun postVisitDirectory(dir: Path, exception: java.io.IOException?): FileVisitResult {
                    if (exception != null) throw exception
                    require(dir.normalize().startsWith(target))
                    Files.delete(dir)
                    return FileVisitResult.CONTINUE
                }
            })
        }
        check(!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) { "Old generation data remains; retry on next launch" }
        check(journalRoot.isDirectory || journalRoot.mkdirs())
        val pending = File(journalRoot, "$MARKER.pending")
        pending.outputStream().use { output ->
            output.write("saber-2.0.0: official-app generation tree removed\n".toByteArray())
            output.fd.sync()
        }
        Files.move(pending.toPath(), marker.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
}
