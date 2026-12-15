package com.xuesui.englishapp.dictionary.query

import com.xuesui.englishapp.dictionary.data.DictionaryEntity
import com.xuesui.englishapp.dictionary.data.DictionaryResourceEntity
import com.xuesui.englishapp.dictionary.data.DictionarySourceType
import com.xuesui.englishapp.dictionary.data.DictionaryStatus
import com.xuesui.englishapp.dictionary.data.DictionaryWithResources
import com.xuesui.englishapp.dictionary.engine.MdictEngine
import com.xuesui.englishapp.dictionary.engine.MdictEntry
import com.xuesui.englishapp.dictionary.engine.MdictHeadword
import com.xuesui.englishapp.dictionary.engine.MdictMetadata
import com.xuesui.englishapp.dictionary.engine.MdictResource
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryQueryCoordinatorTest {
    @Test
    fun exactHitsInLaterSourcesSuppressAllSuggestionsAndCacheMisses() = runBlocking {
        val first = FakeEngine(suggestions = listOf("One", "only"))
        val second = FakeEngine(mapOf("word" to "hit"), listOf("ONE", "once"))
        val sources = listOf(dictionary("first", 0), dictionary("second", 1))
        DictionaryQueryCoordinator({ sources }) {
            if (it.dictionary.id == "first") first else second
        }.use { c ->
            repeat(3) {
                assertEquals("hit", c.query("word").selectedResult?.html)
                assertEquals(0, first.prefixCalls + second.prefixCalls)
            }
            repeat(2) { assertEquals(listOf("One", "only", "once"), c.query("on").suggestions) }
            assertEquals(2, first.exactCalls)
            assertEquals(2, second.exactCalls)
            assertEquals(1, first.prefixCalls)
            assertEquals(1, second.prefixCalls)
        }
    }

    @Test
    fun versionAndDisableEvictBothCachesWhileFontChangesReuseTheEntry() = runBlocking {
        val source = dictionary("one", 0)
        val part = DictionaryResourceEntity("part", "one", "one.mdd", "v1", 0)
        var enabled = listOf(source.copy(resources = listOf(part)))
        val engines = mutableListOf<FakeEngine>()
        DictionaryQueryCoordinator({ enabled }) {
            FakeEngine(mapOf("word" to "v${engines.size}")).also(engines::add)
        }.use { c ->
            assertEquals("v0", c.query("word").selectedResult?.html)
            c.readSelectedResource("/a")!!.bytes[0] = 0
            assertEquals(1, c.readSelectedResource("/a")!!.bytes[0].toInt())
            assertEquals(1, engines.single().resourceCalls)
            enabled = listOf(enabled.single().copy(dictionary = source.dictionary.copy(fontLevel = 9)))
            assertEquals(9, c.query("word").selectedResult?.fontLevel)
            assertEquals(1, engines.single().exactCalls)
            enabled = listOf(source.copy(resources = listOf(part.copy(mddSha256 = "v2"))))
            assertEquals("v1", c.query("word").selectedResult?.html)
            c.readSelectedResource("/a")
            assertEquals(1, engines.last().resourceCalls)
            enabled = listOf(enabled.single().copy(dictionary = source.dictionary.copy(mdxSha256 = "v2")))
            assertEquals("v2", c.query("word").selectedResult?.html)
            enabled = emptyList()
            assertTrue(c.query("word").tabs.isEmpty())
            assertNull(c.readSelectedResource("/a"))
            enabled = listOf(source)
            assertEquals("v3", c.query("word").selectedResult?.html)
        }
    }

    @Test
    fun cacheEnforcesBothBudgetsAndRefreshesRecency() {
        val cache = LookupCache<String>(2, 20)
        cache.put("a", "1", "first", 4)
        cache.put("b", "2", "second", 4)
        assertEquals("first", cache.get("a", "1"))
        cache.put("c", "3", "third", 4)
        assertNull(cache.get("b", "2"))
        cache.put("d", "4", "large", 16)
        assertNull(cache.get("a", "1"))
        assertNull(cache.get("c", "3"))
        cache.put("e", "5", "bypass", 17)
        assertNull(cache.get("e", "5"))
        assertEquals("large", cache.get("d", "4"))
    }

    @Test
    fun usesLocaleRootAndPreservesDictionaryOrderWithSingleSelectedHtml() = runBlocking {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        try {
            val dictionaries = listOf(dictionary("second", 0), dictionary("first", 1))
            val engines = mapOf(
                "second" to FakeEngine(entries = mapOf("INDEX" to "second html")),
                "first" to FakeEngine(entries = mapOf("INDEX" to "first html")),
            )
            val coordinator = DictionaryQueryCoordinator(
                enabledProvider = { dictionaries },
                engineOpener = { engines.getValue(it.dictionary.id) },
            )

            val result = coordinator.query("INDEX")

            assertEquals("index", result.normalizedQuery)
            assertEquals(listOf("second", "first"), result.tabs.map { it.dictionaryId })
            assertEquals("second", result.selectedDictionaryId)
            assertEquals(2, result.tabs.count { it.html != null })
            assertEquals("second html", result.selectedResult?.html)
            coordinator.close()
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun managementRefreshKeepsSelectionAcrossReorderAndFallsBackWhenDisabled() = runBlocking {
        var enabled = listOf(dictionary("first", 0), dictionary("second", 1))
        val coordinator = DictionaryQueryCoordinator(
            enabledProvider = { enabled },
            engineOpener = { FakeEngine(entries = mapOf("word" to it.dictionary.id)) },
        )
        coordinator.use {
            assertEquals("first", it.query("word").selectedDictionaryId)
            val selected = it.selectDictionary("second").selectedDictionaryId
            enabled = listOf(dictionary("extra", 0), dictionary("second", 1), dictionary("first", 2))
            assertEquals("second", it.query("word", selected).selectedResult?.html)
            enabled = enabled.filterNot { entry -> entry.dictionary.id == selected }
            assertEquals("extra", it.query("word", selected).selectedResult?.html)
        }
    }

    @Test
    fun deduplicatesPrefixSuggestionsAcrossDictionaries() = runBlocking {
        val coordinator = DictionaryQueryCoordinator(
            enabledProvider = { listOf(dictionary("one", 0), dictionary("two", 1)) },
            engineOpener = {
                if (it.dictionary.id == "one") FakeEngine(suggestions = listOf("Apple", "apply"))
                else FakeEngine(suggestions = listOf("APPLE", "appetite"))
            },
        )

        val result = coordinator.query("app")

        assertEquals(listOf("Apple", "apply", "appetite"), result.suggestions)
        assertNull(result.selectedResult?.html)
        coordinator.close()
    }

    @Test
    fun internalLinkReplacesCurrentQueryWithoutBackStack() = runBlocking {
        val engine = FakeEngine(entries = mapOf("one" to "1", "two" to "2"))
        val coordinator = DictionaryQueryCoordinator(
            enabledProvider = { listOf(dictionary("only", 0)) },
            engineOpener = { engine },
        )
        coordinator.query("one")

        val replaced = coordinator.openInternalLink("two")

        assertEquals("two", replaced.displayQuery)
        assertEquals("2", replaced.selectedResult?.html)
        assertEquals(replaced, coordinator.snapshot)
        coordinator.close()
    }

    @Test
    fun parserFailureIsIsolatedToOneDictionary() = runBlocking {
        val coordinator = DictionaryQueryCoordinator(
            enabledProvider = { listOf(dictionary("bad", 0), dictionary("good", 1)) },
            engineOpener = {
                if (it.dictionary.id == "bad") error("broken dictionary")
                FakeEngine(entries = mapOf("word" to "definition"))
            },
        )

        val result = coordinator.query("word")

        assertTrue(result.tabs.first().error!!.contains("broken"))
        assertEquals("definition", result.tabs.last().html)
        coordinator.close()
    }

    @Test
    fun eachResultTabCarriesOnlyItsDictionaryFontLevel() = runBlocking {
        val dictionaries = listOf(
            dictionary("small", 0).copy(dictionary = dictionary("small", 0).dictionary.copy(fontLevel = 2)),
            dictionary("large", 1).copy(dictionary = dictionary("large", 1).dictionary.copy(fontLevel = 9)),
        )
        val coordinator = DictionaryQueryCoordinator(
            enabledProvider = { dictionaries },
            engineOpener = { FakeEngine(entries = mapOf("word" to "definition")) },
        )

        val result = coordinator.query("word")

        assertEquals(listOf(2, 9), result.tabs.map { it.fontLevel })
        assertEquals(2, result.selectedResult?.fontLevel)
        assertEquals(9, coordinator.selectDictionary("large").selectedResult?.fontLevel)
        coordinator.close()
    }

    @Test
    fun queryResourceReadAndCloseShareOneEngineSynchronizationBoundary() = runBlocking {
        val engine = BlockingEngine()
        val coordinator = DictionaryQueryCoordinator(
            enabledProvider = { listOf(dictionary("only", 0)) },
            engineOpener = { engine },
        )
        coordinator.query("initial")
        engine.blockNextLookup.set(true)

        val query = async(Dispatchers.Default) { coordinator.query("next") }
        assertTrue(engine.lookupStarted.await(5, TimeUnit.SECONDS))
        val resource = async(Dispatchers.Default) { coordinator.readSelectedResource("/image.png") }
        delay(50)
        assertTrue("resource read must wait for active query", !resource.isCompleted)
        engine.allowLookup.countDown()

        query.await()
        assertEquals("image/png", resource.await()?.mediaType)
        assertTrue("engine calls overlapped", !engine.concurrentCallDetected.get())
        coordinator.close()
    }

    private fun dictionary(id: String, order: Int) = DictionaryWithResources(
        dictionary = DictionaryEntity(
            id = id,
            displayName = id,
            sourceType = DictionarySourceType.IMPORTED,
            privateMdxPath = "$id.mdx",
            mdxSha256 = id.padEnd(64, '0'),
            enabled = true,
            displayOrder = order,
            formatVersion = "2.0",
            runtimeStatus = DictionaryStatus.READY,
            createdAt = 1,
            updatedAt = 1,
        ),
        resources = emptyList(),
    )

    private class FakeEngine(
        private val entries: Map<String, String> = emptyMap(),
        private val suggestions: List<String> = emptyList(),
    ) : MdictEngine {
        override val metadata = MdictMetadata("fake", null, "2.0", "UTF-8", true, entries.size.toLong())
        var exactCalls = 0
        var prefixCalls = 0
        var resourceCalls = 0
        override fun exactLookup(query: String): MdictEntry? {
            exactCalls++
            return entries.entries.firstOrNull { it.key.equals(query, ignoreCase = true) }
                ?.let { MdictEntry(it.key, it.value) }
        }
        override fun prefixLookup(prefix: String, limit: Int): List<MdictHeadword> {
            prefixCalls++
            return suggestions.take(limit).mapIndexed { index, value -> MdictHeadword(value, index.toLong()) }
        }
        override fun readResource(path: String): MdictResource {
            resourceCalls++
            return MdictResource(path, byteArrayOf(1), "text/css")
        }
        override fun close() = Unit
    }

    private class BlockingEngine : MdictEngine {
        override val metadata = MdictMetadata("blocking", null, "2.0", "UTF-8", false, 2)
        val blockNextLookup = AtomicBoolean(false)
        val lookupStarted = CountDownLatch(1)
        val allowLookup = CountDownLatch(1)
        val concurrentCallDetected = AtomicBoolean(false)
        private val inCall = AtomicBoolean(false)

        override fun exactLookup(query: String): MdictEntry {
            enter()
            try {
                if (blockNextLookup.compareAndSet(true, false)) {
                    lookupStarted.countDown()
                    check(allowLookup.await(5, TimeUnit.SECONDS))
                }
                return MdictEntry(query, "<p>$query</p>")
            } finally {
                inCall.set(false)
            }
        }

        override fun prefixLookup(prefix: String, limit: Int): List<MdictHeadword> = emptyList()

        override fun readResource(path: String): MdictResource {
            enter()
            return try {
                MdictResource(path, byteArrayOf(1), "image/png")
            } finally {
                inCall.set(false)
            }
        }

        override fun close() {
            enter()
            inCall.set(false)
        }

        private fun enter() {
            if (!inCall.compareAndSet(false, true)) concurrentCallDetected.set(true)
        }
    }
}
