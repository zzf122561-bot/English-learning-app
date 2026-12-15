package com.xuesui.englishapp.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xuesui.englishapp.contracts.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

class MediaTestActivity : ComponentActivity()

/** Compile-only in this delivery. Running requires a foreground instrumentation host/device. */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(UnstableApi::class)
class MediaAndroidTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (!condition()) { check(System.nanoTime() < deadline) { "Media condition timed out" }; Thread.sleep(25) }
    }
    @Test fun androidImportUsesWorkerAndAtomicPrivateStorage() = runBlocking {
        val fake = FakeDocuments()
        val documents = object : StudyDocumentGateway by fake {
            override suspend fun importDocument(document: StudyDocument, originalFileName: String): StudyDocumentBinding {
                assertNotEquals(Looper.getMainLooper(), Looper.myLooper())
                return fake.importDocument(document, originalFileName)
            }
        }
        val result = importStudyPackage(context, PackageFixtures.zip().inputStream(), documents)
        try {
            val lease = MediaRegistry.get(context).store.acquire(result.documentId, documents)
            assertTrue(lease.selection.files.all { it.canonicalPath.startsWith(context.noBackupFilesDir.canonicalPath) })
            lease.close(); recoverStudyPackages(context, documents); assertEquals(1, fake.imports)
        } finally { removeStudyPackageAudio(context, result.articleId) }
    }
    @Test fun serviceStartsSilentSessionControlsSingleAndFullAndReleases() {
        ActivityScenario.launch(MediaTestActivity::class.java).use {
            val fake = FakeDocuments()
            val imported = runBlocking { importStudyPackage(context, PackageFixtures.zip().inputStream(), fake) }
            val runtime = MediaRegistry.get(context).playback
            var controller: MediaController? = null
            try {
                onMain { runtime.stop(); context.startService(Intent(context, StudyMediaService::class.java)) }
                val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, StudyMediaService::class.java))).buildAsync()
                controller = future.get(15, TimeUnit.SECONDS)
                val active = controller
                onMain {
                    assertFalse(active.playWhenReady)
                    assertEquals(MediaPhase.IDLE, runtime.state.value.phase)
                    assertFalse(runtime.hasPendingProgressTick())
                    runtime.play(imported.documentId, 1, fake)
                }
                await { runtime.state.value.phase == MediaPhase.COMPLETED }
                assertEquals(listOf(1), runtime.state.value.indexes); assertEquals(1, runtime.state.value.paragraph)
                onMain {
                    assertFalse(runtime.hasPendingProgressTick())
                    assertFalse(active.playWhenReady); active.seekTo(20); assertFalse(active.playWhenReady)
                }
                onMain { active.setPlaybackSpeed(1.25f); active.play() }
                await { runtime.state.value.phase == MediaPhase.COMPLETED && runtime.state.value.speed == 1.25f }
                onMain { runtime.play(imported.documentId, null, fake) }
                await { runtime.state.value.phase == MediaPhase.COMPLETED && runtime.state.value.single == null }
                assertEquals(listOf(0, 1), runtime.state.value.indexes); assertEquals(1, runtime.state.value.paragraph)
                onMain { assertFalse(active.availableCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS)); active.stop() }
                assertEquals(MediaPhase.IDLE, runtime.state.value.phase)
                onMain { assertFalse(runtime.hasPendingProgressTick()) }
            } finally {
                onMain { controller?.release(); runtime.stop(); context.stopService(Intent(context, StudyMediaService::class.java)) }
                runBlocking { removeStudyPackageAudio(context, imported.articleId) }
            }
        }
    }
}
