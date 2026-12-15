package com.xuesui.englishapp.dictionary.engine.internal

import java.util.Locale

/** Ordinals always refer to the unmodified file order, including canonical duplicates. */
internal class KeyIndex(private val keys: List<KeyRecord>) {
    private val exact by lazy { ExactBuckets() }
    private val first by lazy { PrefixBuckets(257, prefixLength = 1) }
    private val pair by lazy { PrefixBuckets(4093, prefixLength = 2) }

    fun exactKey(value: String): Int? = exact.find(canonical(value))

    private inner class ExactBuckets {
        private val heads = IntArray(keys.size.coerceAtLeast(1)) { -1 }
        private val next = IntArray(keys.size)
        private var indexed = 0

        // Extend once in file order, stopping as soon as the first matching key is seen.
        @Synchronized
        fun find(query: String): Int? {
            val target = (query.hashCode() and Int.MAX_VALUE) % heads.size
            var index = heads[target]
            var earliest: Int? = null
            while (index >= 0) {
                if (canonical(keys[index].key) == query) earliest = index
                index = next[index]
            }
            if (earliest != null) return earliest
            while (indexed < keys.size) {
                val key = keys[indexed].key
                val slot = bucket(key, 0, heads.size)
                val ordinal = indexed++
                next[ordinal] = heads[slot]
                heads[slot] = ordinal
                if (slot == target && canonical(key) == query) return ordinal
            }
            return null
        }
    }

    fun prefixOrdinals(value: String, limit: Int): List<Int> {
        if (limit <= 0) return emptyList()
        val query = canonical(value)
        if (query.isEmpty()) return keys.indices.take(limit.coerceAtMost(keys.size))
        val buckets = if (query.length == 1) first else pair
        val result = mutableListOf<Int>()
        var index = buckets.start(query)
        while (index >= 0 && result.size < limit) {
            if (canonical(keys[index].key).startsWith(query)) result.add(index)
            index = buckets.next[index]
        }
        return result
    }

    private inner class PrefixBuckets(size: Int, private val prefixLength: Int) {
        private val heads = IntArray(size) { -1 }
        val next = IntArray(keys.size)

        init {
            // Prepend in reverse so suggestions can stop at the requested source-order limit.
            for (index in keys.indices.reversed()) {
                val bucket = bucket(keys[index].key, prefixLength, heads.size)
                if (bucket < 0) continue
                next[index] = heads[bucket]
                heads[bucket] = index
            }
        }

        fun start(name: String): Int = heads[bucket(name, prefixLength, heads.size)]
    }

    private fun bucket(name: String, prefixLength: Int, size: Int): Int {
        // Hash ASCII directly. Unicode lowercasing can expand or depend on context.
        var hash = 0
        val length = if (prefixLength == 0) name.length else minOf(prefixLength, name.length)
        for (i in 0 until length) {
            val ch = name[i]
            val folded = when {
                ch in 'A'..'Z' -> ch.code + 32
                ch == '/' -> '\\'.code
                ch.code < 128 -> ch.code
                else -> {
                    val normalized = canonical(name)
                    if (normalized.length < prefixLength) return -1
                    val fullHash = if (prefixLength == 0) normalized.hashCode()
                        else normalized.take(prefixLength).hashCode()
                    return (fullHash and Int.MAX_VALUE) % size
                }
            }
            hash = hash * 31 + folded
        }
        if (name.length < prefixLength) return -1
        return (hash and Int.MAX_VALUE) % size
    }

    private fun canonical(value: String) = value.replace('/', '\\').lowercase(Locale.ROOT)
}
