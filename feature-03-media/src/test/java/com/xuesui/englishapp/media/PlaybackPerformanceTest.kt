package com.xuesui.englishapp.media

import java.io.File
import java.util.Locale
import kotlin.system.measureNanoTime
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Opt-in local sample. Only aggregate measurements may leave the temporary installation. */
class PlaybackPerformanceTest {
    @get:Rule val temp = TemporaryFolder.builder().assureDeletion().build()

    @Test fun installedStudyPlayback() = runBlocking {
        val sample = File("D:/Codex_Project/Codex_EnglishApp/_manager/artifacts/studio/v0.1.0/test.001/samples/A0001-A1412-complete.saber.zip")
        assumeTrue(System.getenv("SABER_MEDIA_BENCHMARK") == "118" && sample.isFile)
        try {
            val store = MediaStore(temp.newFolder())
            val gateway = FakeDocuments()
            val id = store.import(sample.inputStream(), gateway).documentId
            check(gateway.documents.getValue(id).paragraphs.size == 118)
            for (full in listOf(false, true)) {
                val times = mutableListOf<Long>()
                var bytes = 0L
                var checks = 0
                repeat(23) { run ->
                    val index = if (full) 0 else (run * 37 + 17) % 118
                    lateinit var lease: AudioLease
                    val nanos = measureNanoTime {
                        lease = store.acquire(id, gateway)
                        try { lease.verify(index) } catch (failure: Throwable) {
                            lease.close()
                            throw failure
                        }
                    }
                    lease.use {
                        check(index in it.selection.files.indices)
                        if (run >= 3) {
                            times += nanos
                            checks++
                            bytes += it.selection.files[index].length()
                        }
                    }
                }
                times.sort()
                println(String.format(Locale.ROOT,
                    "full=%b n=%d medianMs=%.3f p95Ms=%.3f wavChecks=%d wavBytes=%d",
                    full, times.size, (times[9] + times[10]) / 2e6, times[18] / 1e6, checks, bytes))
            }
        } catch (failure: Throwable) {
            throw AssertionError("Playback measurement failed (${failure.javaClass.simpleName})")
        }
    }
}
