package com.xuesui.englishapp.dictionary.query

/** Owned by the coordinator under engineLock. Weights count estimated payload, not JVM overhead. */
internal class LookupCache<T : Any>(private val countLimit: Int, private val byteLimit: Int) {
    private data class Key(val id: String, val input: String)
    private data class Item<T>(val value: T, val bytes: Int)

    private val entries = LinkedHashMap<Key, Item<T>>(16, 0.75f, true)
    private var bytes = 0

    fun get(id: String, input: String): T? = entries[Key(id, input)]?.value

    fun put(id: String, input: String, value: T, payloadBytes: Long) {
        val key = Key(id, input)
        entries.remove(key)?.let { bytes -= it.bytes }
        val weight = payloadBytes + 2L * (id.length.toLong() + input.length)
        if (weight !in 0..byteLimit.toLong()) return
        val iterator = entries.values.iterator()
        while (entries.size >= countLimit || bytes > byteLimit - weight) {
            bytes -= iterator.next().bytes
            iterator.remove()
        }
        entries[key] = Item(value, weight.toInt())
        bytes += weight.toInt()
    }

    fun invalidate(id: String) {
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key.id == id) {
                bytes -= entry.value.bytes
                iterator.remove()
            }
        }
    }

    fun clear() {
        entries.clear()
        bytes = 0
    }
}
