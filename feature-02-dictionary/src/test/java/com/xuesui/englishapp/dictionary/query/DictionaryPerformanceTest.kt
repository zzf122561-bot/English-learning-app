package com.xuesui.englishapp.dictionary.query

import com.xuesui.englishapp.dictionary.data.DictionaryEntity
import com.xuesui.englishapp.dictionary.data.DictionaryResourceEntity
import com.xuesui.englishapp.dictionary.data.DictionaryWithResources
import com.xuesui.englishapp.dictionary.engine.MdictEngine
import com.xuesui.englishapp.dictionary.engine.MdictSource
import com.xuesui.englishapp.dictionary.engine.PureKotlinMdictEngine
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in offline comparison, using only the two authorized local sources. Logs aggregates only. */
class DictionaryPerformanceTest {
    @Test
    fun measureQueries() = runBlocking {
        assumeTrue(System.getenv("SABER_DICTIONARY_BENCH") == "1")
        val root = File("..").canonicalFile
        val sources = listOf(
            "柯林斯双解学习词典/柯林斯高阶英汉双解学习词典（好看）",
            "牛津9英英(推荐)/Oxford ALD_9th_En-En",
        ).mapIndexed { i, base ->
            val path = File(root, "dictionary-users/$base").path
            val id = i.toString()
            DictionaryWithResources(
                DictionaryEntity(id, id, "BUILTIN", "$path.mdx", id, true, i, "2.0", "READY", 0, 0),
                listOf(DictionaryResourceEntity(id, id, "$path.mdd", id, 0)),
            )
        }
        val counters = Counts()
        val engines = mutableListOf<PureKotlinMdictEngine>()
        fun coordinator() = DictionaryQueryCoordinator({ sources }) { source ->
            val engine = PureKotlinMdictEngine.open(MdictSource(
                File(source.dictionary.privateMdxPath), source.resources.map { File(it.privateMddPath) },
            ))
            engines.add(engine)
            object : MdictEngine by engine {
                override fun exactLookup(query: String) = engine.exactLookup(query).also { counters.exact++ }
                override fun prefixLookup(prefix: String, limit: Int) =
                    engine.prefixLookup(prefix, limit).also { counters.prefix++ }
                override fun readResource(path: String) = engine.readResource(path).also { counters.resources++ }
            }
        }
        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        fun allocated() = bean.currentThreadAllocatedBytes
        suspend fun measure(label: String, n: Int, op: suspend (Int) -> Unit) {
            val before = counters.copy()
            val nanos = LongArray(n)
            val bytes = allocated()
            repeat(n) {
                val start = System.nanoTime()
                op(it)
                nanos[it] = System.nanoTime() - start
            }
            val allocatedBytes = allocated() - bytes
            nanos.sort()
            fun millis(rank: Double) = String.format(Locale.ROOT, "%.4f", nanos[ceil(n * rank).toInt() - 1] / 1e6)
            println("DICT_PERF $label n=$n medianMs=${millis(.5)} p95Ms=${millis(.95)} " +
                "allocatedBytes=$allocatedBytes exact=${counters.exact - before.exact} " +
                "prefix=${counters.prefix - before.prefix} resources=${counters.resources - before.resources}")
        }
        suspend fun cold() {
            coordinator().use { check(it.query("apple").tabs.any { tab -> tab.html != null }) }
            engines.clear()
        }
        repeat(3) { cold() }
        measure("openFirstClose", 21) { cold() }
        val runtime = Runtime.getRuntime()
        fun heap(): Long {
            System.gc()
            return runtime.totalMemory() - runtime.freeMemory()
        }
        val initial = heap()
        coordinator().use { c ->
            c.query("apple")
            val words = listOf("apple", "book", "good", "school", "water", "read", "time", "house",
                "bird", "window", "work", "quick", "green", "city", "life", "world")
            val keys = engines.map { it.resourceKeys().first { key -> key.endsWith(".css", true) } }
            val sparse = engines.flatMap { engine ->
                (1..8).map { engine.headwordAt((engine.metadata.entryCount * it / 9).toInt()) }
            }
            repeat(2) { words.forEach { check(c.query(it).tabs.any { tab -> tab.html != null }) } }
            measure("continuous", 160) { c.query(words[it % words.size]) }
            var singles = 0
            measure("sampled", 80) {
                if (c.query(sparse[it % sparse.size]).tabs.count { tab -> tab.html != null } == 1) singles++
            }
            measure("uniqueMiss", 100) {
                val result = c.query("zzzz-saber-absent-$it")
                check(result.tabs.all { tab -> tab.html == null && tab.error == null } && result.suggestions.isEmpty())
            }
            measure("repeatMiss", 100) { c.query("zzzz-saber-absent-99") }
            measure("css", 100) {
                c.selectDictionary((it % 2).toString())
                check(c.readSelectedResource(keys[it % 2]) != null)
            }
            val retained = heap() - initial
            println("DICT_PERF retainedHeapDelta=$retained singleHits=$singles " +
                "keys=${engines.sumOf { it.diagnostics.indexedKeyCount }} " +
                "maxRead=${engines.maxOf { it.diagnostics.maxSingleFileReadBytes }}")
        }
    }

    private data class Counts(var exact: Int = 0, var prefix: Int = 0, var resources: Int = 0)
}
