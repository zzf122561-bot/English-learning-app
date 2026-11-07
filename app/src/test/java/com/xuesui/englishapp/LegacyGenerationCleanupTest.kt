package com.xuesui.englishapp

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class LegacyGenerationCleanupTest {
    @Test fun removesOnlyGenerationTreeAndIsReentrant() {
        val root = Files.createTempDirectory("saber-cleanup").toFile()
        try {
            val noBackup = File(root, "no-backup").apply { mkdirs() }
            val old = File(noBackup, "model-probe-v1/results/sample.wav").apply { parentFile.mkdirs(); writeText("old audio") }
            File(noBackup, "model-probe-v1/models/old.gguf").apply { parentFile.mkdirs(); writeText("model") }
            val study = File(root, "databases/word-memory.db").apply { parentFile.mkdirs(); writeText("study state") }
            val dictionary = File(root, "databases/englishapp_dictionary.db").apply { writeText("dictionary state") }
            val media = File(noBackup, "saber-media/current.wav").apply { parentFile.mkdirs(); writeText("new audio") }
            val journal = File(noBackup, "saber-upgrades")
            LegacyGenerationCleanup.run(noBackup, journal)
            LegacyGenerationCleanup.run(noBackup, journal)
            assertFalse(old.exists())
            assertEquals("study state", study.readText())
            assertEquals("dictionary state", dictionary.readText())
            assertEquals("new audio", media.readText())
            assertTrue(File(journal, "generation-retired-v2.done").isFile)
        } finally { root.deleteRecursively() }
    }

    @Test fun pendingMarkerFromInterruptedRunDoesNotSkipRemainingFiles() {
        val root = Files.createTempDirectory("saber-cleanup-resume").toFile()
        try {
            val journal = File(root, "saber-upgrades").apply { mkdirs() }
            File(journal, "generation-retired-v2.done.pending").writeText("interrupted")
            val old = File(root, "model-probe-v1/cache-index/partial").apply { parentFile.mkdirs(); writeText("partial") }
            LegacyGenerationCleanup.run(root, journal)
            assertFalse(old.exists())
            assertTrue(File(journal, "generation-retired-v2.done").isFile)
        } finally { root.deleteRecursively() }
    }
}
