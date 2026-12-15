package com.xuesui.englishapp.dictionary.query

import com.xuesui.englishapp.dictionary.data.DictionaryWithResources
import com.xuesui.englishapp.dictionary.engine.MdictEngine
import com.xuesui.englishapp.dictionary.engine.MdictResource
import com.xuesui.englishapp.dictionary.engine.MdictSource
import com.xuesui.englishapp.dictionary.engine.PureKotlinMdictEngine
import com.xuesui.englishapp.dictionary.web.DictionaryHtmlRewriter
import com.xuesui.englishapp.dictionary.web.RewrittenDictionaryHtml
import java.io.Closeable
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class DictionaryResultTab(
    val dictionaryId: String,
    val displayName: String,
    val html: String?,
    val error: String?,
    val embeddedAudioPaths: List<String> = emptyList(),
    val httpsAudioUrls: List<String> = emptyList(),
    val fontLevel: Int = 5,
)

internal data class DictionaryQuerySnapshot(
    val displayQuery: String,
    val normalizedQuery: String,
    val tabs: List<DictionaryResultTab>,
    val selectedDictionaryId: String?,
    val suggestions: List<String>,
) {
    val selectedResult: DictionaryResultTab?
        get() = tabs.firstOrNull { it.dictionaryId == selectedDictionaryId }
}

internal class DictionaryQueryCoordinator(
    private val enabledProvider: suspend () -> List<DictionaryWithResources>,
    private val engineOpener: (DictionaryWithResources) -> MdictEngine = { dictionary ->
        PureKotlinMdictEngine.open(
            MdictSource(
                mdxFile = File(dictionary.dictionary.privateMdxPath),
                mddFiles = dictionary.resources.sortedBy { it.partOrder }.map { File(it.privateMddPath) },
            ),
        )
    },
) : Closeable {
    private val engineLock = Any()
    private val snapshotLock = Any()
    private val engines = linkedMapOf<String, MdictEngine>()
    private val openErrors = linkedMapOf<String, String>()
    private data class Version(val path: String, val hash: String, val parts: List<Pair<String, String>>)
    private data class Lookup(val document: RewrittenDictionaryHtml?, val suggestions: List<String>? = null)
    private val engineSignatures = linkedMapOf<String, Version>()
    private val results = LookupCache<Lookup>(96, 2 * 1024 * 1024)
    private val resources = LookupCache<MdictResource>(32, 1024 * 1024)
    @Volatile var snapshot = DictionaryQuerySnapshot("", "", emptyList(), null, emptyList())
        private set

    suspend fun query(rawQuery: String, preferredDictionary: String? = null): DictionaryQuerySnapshot {
        val displayQuery = rawQuery.trim()
        val normalized = displayQuery.lowercase(Locale.ROOT)
        val dictionaries = enabledProvider()
        val coroutineContext = currentCoroutineContext()
        return synchronized(engineLock) {
            coroutineContext.ensureActive()
            synchronizeEngines(dictionaries, coroutineContext)
            if (displayQuery.isEmpty()) {
                return@synchronized DictionaryQuerySnapshot(displayQuery, normalized, emptyList(), null, emptyList())
                    .also(::publishSnapshot)
            }

            val suggestions = linkedMapOf<String, String>()
            val tabs = dictionaries.mapTo(mutableListOf()) { dictionary ->
                coroutineContext.ensureActive()
                val id = dictionary.dictionary.id
                val engine = engines[id]
                if (engine == null) {
                    DictionaryResultTab(
                        id,
                        dictionary.dictionary.displayName,
                        null,
                        openErrors[id] ?: "词典无法打开",
                        fontLevel = dictionary.dictionary.fontLevel,
                    )
                } else {
                    try {
                        val lookup = results.get(id, displayQuery) ?: run {
                            val document = engine.exactLookup(displayQuery)?.let { DictionaryHtmlRewriter.rewrite(it.html) }
                            val chars = document?.run {
                                html.length.toLong() + embeddedAudioPaths.sumOf { it.length.toLong() } +
                                    httpsAudioUrls.sumOf { it.length.toLong() } + internalLinkTypes.sumOf { it.length.toLong() }
                            } ?: 0L
                            Lookup(document).also { results.put(id, displayQuery, it, chars * 2) }
                        }
                        val rewritten = lookup.document
                        DictionaryResultTab(
                            id,
                            dictionary.dictionary.displayName,
                            rewritten?.html,
                            null,
                            rewritten?.embeddedAudioPaths.orEmpty().toList(),
                            rewritten?.httpsAudioUrls.orEmpty().toList(),
                            dictionary.dictionary.fontLevel,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        DictionaryResultTab(
                            id,
                            dictionary.dictionary.displayName,
                            null,
                            error.message ?: "解析失败",
                            fontLevel = dictionary.dictionary.fontLevel,
                        )
                    }
                }
            }
            if (tabs.none { it.html != null }) {
                for (index in tabs.indices) {
                    coroutineContext.ensureActive()
                    val tab = tabs[index]
                    if (tab.error != null) continue
                    val id = tab.dictionaryId
                    val engine = engines[id] ?: continue
                    try {
                        val words = results.get(id, displayQuery)?.suggestions ?: run {
                            val values = engine.prefixLookup(displayQuery, 24).map { it.value }
                            results.put(id, displayQuery, Lookup(null, values), values.sumOf { it.length * 2L })
                            values
                        }
                        words.forEach { suggestions.putIfAbsent(it.lowercase(Locale.ROOT), it) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        tabs[index] = tab.copy(error = error.message ?: "建议查询失败")
                    }
                }
            }
            coroutineContext.ensureActive()
            val selected = preferredDictionary?.takeIf { id -> tabs.any { it.dictionaryId == id } }
                ?: tabs.firstOrNull { it.html != null }?.dictionaryId
                ?: tabs.firstOrNull()?.dictionaryId
            DictionaryQuerySnapshot(
                displayQuery = displayQuery,
                normalizedQuery = normalized,
                tabs = tabs,
                selectedDictionaryId = selected,
                suggestions = suggestions.values.toList(),
            ).also(::publishSnapshot)
        }
    }

    fun selectDictionary(dictionaryId: String): DictionaryQuerySnapshot = synchronized(snapshotLock) {
        require(snapshot.tabs.any { it.dictionaryId == dictionaryId }) { "Unknown dictionary tab" }
        snapshot.copy(selectedDictionaryId = dictionaryId).also { snapshot = it }
    }

    /** Internal links replace the current query; no module-local back stack is created. */
    suspend fun openInternalLink(query: String): DictionaryQuerySnapshot = query(query)

    fun readSelectedResource(path: String): MdictResource? = synchronized(engineLock) {
        val id = snapshot.selectedDictionaryId ?: return null
        resources.get(id, path)?.let { return it.copy(bytes = it.bytes.copyOf()) }
        val resource = engines[id]?.readResource(path) ?: return null
        if (resource.bytes.size <= 256 * 1024) {
            val bytes = resource.bytes.size + 2L * (resource.canonicalPath.length + resource.mediaType.orEmpty().length)
            resources.put(id, path, resource.copy(bytes = resource.bytes.copyOf()), bytes)
        }
        resource
    }

    override fun close() = synchronized(engineLock) {
        engines.values.forEach { runCatching { it.close() } }
        engines.clear()
        openErrors.clear()
        engineSignatures.clear()
        results.clear()
        resources.clear()
        publishSnapshot(DictionaryQuerySnapshot("", "", emptyList(), null, emptyList()))
    }

    private fun discard(id: String) {
        runCatching { engines.remove(id)?.close() }
        openErrors.remove(id)
        engineSignatures.remove(id)
        results.invalidate(id)
        resources.invalidate(id)
    }

    private fun synchronizeEngines(
        dictionaries: List<DictionaryWithResources>,
        coroutineContext: kotlin.coroutines.CoroutineContext,
    ) {
        val enabledIds = dictionaries.mapTo(linkedSetOf()) { it.dictionary.id }
        engineSignatures.keys.filterNot(enabledIds::contains).forEach(::discard)
        dictionaries.forEach { dictionary ->
            coroutineContext.ensureActive()
            val id = dictionary.dictionary.id
            val signature = Version(
                dictionary.dictionary.privateMdxPath, dictionary.dictionary.mdxSha256,
                dictionary.resources.sortedBy { it.partOrder }.map { it.privateMddPath to it.mddSha256 },
            )
            if (engineSignatures[id] != null && engineSignatures[id] != signature) {
                discard(id)
            }
            if (engines[id] == null && openErrors[id] == null) {
                try {
                    engines[id] = engineOpener(dictionary)
                    engineSignatures[id] = signature
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    openErrors[id] = error.message ?: "词典无法打开"
                    engineSignatures[id] = signature
                }
            }
        }
    }

    private fun publishSnapshot(value: DictionaryQuerySnapshot) {
        synchronized(snapshotLock) { snapshot = value }
    }
}
