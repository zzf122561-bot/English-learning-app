package com.xuesui.englishapp.media

/** Frozen paragraph scope: a one-paragraph selection cannot advance into the rest of the article. */
internal class PlaybackQueue(val indexes: List<Int>) {
    init { require(indexes.isNotEmpty() && indexes.distinct().size == indexes.size && indexes.all { it >= 0 }) }
    var cursor = 0; private set
    var desired = true; private set
    var completed = false; private set
    val paragraph get() = indexes[cursor]
    fun pause() { desired = false }
    fun resume() { if (completed) { cursor = 0; completed = false }; desired = true }
    fun select(index: Int, play: Boolean = desired): Boolean {
        val position = indexes.indexOf(index); if (position < 0) return false
        cursor = position; desired = play; completed = false; return true
    }
    fun ended() { if (cursor == indexes.lastIndex) { desired = false; completed = true } else cursor++ }
    fun adjacent(direction: Int): Int? { require(direction == -1 || direction == 1); return indexes.getOrNull(cursor + direction) }
}
internal fun boundedSeek(position: Long, duration: Long): Long? = if (duration <= 0) null else position.coerceIn(0, duration)

internal fun seekForCurrentItem(expected: String?, current: String?, position: Long, duration: Long): Long? =
    if (expected != null && current == expected) boundedSeek(position, duration) else null

internal class SelectionFence {
    var epoch = 0L; private set
    fun next(): Long = ++epoch
    fun accepts(ticket: Long) = ticket == epoch
}
