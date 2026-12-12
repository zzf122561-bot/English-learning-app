package com.xuesui.englishapp.media

import org.junit.Assert.*
import org.junit.Test

class PlaybackQueueTest {
    @Test fun staleDragDoesNotSeekAnotherParagraphOrReplacementRevision() {
        assertNull(seekForCurrentItem("rev1:0", "rev1:1", 800, 1500))
        assertNull(seekForCurrentItem("rev1:0", "rev2:0", 800, 1500))
        assertNull(seekForCurrentItem(null, null, 800, 1500))
        assertNull(seekForCurrentItem("rev1:0", "rev1:0", 800, 0))
        assertEquals(1500L, seekForCurrentItem("rev1:0", "rev1:0", 2000, 1500))
    }

    @Test fun adjacentNavigationUsesVisibleParagraphsAndRespectsPausedIntentAtBothEnds() {
        val queue = PlaybackQueue(listOf(0, 1, 2))
        queue.pause()
        assertNull(queue.adjacent(-1))
        assertTrue(queue.select(queue.adjacent(1)!!))
        assertEquals(1, queue.paragraph)
        assertEquals(0, queue.adjacent(-1))
        assertTrue(queue.select(queue.adjacent(1)!!))
        assertNull(queue.adjacent(1))
        assertFalse(queue.select(3))
        assertFalse(queue.desired)
        assertEquals(2, queue.paragraph)
    }
    @Test fun singleParagraphEndsAndNeverAdvances() {
        val queue = PlaybackQueue(listOf(4)); queue.ended()
        assertTrue(queue.completed); assertFalse(queue.desired); assertNull(queue.adjacent(1)); assertEquals(4, queue.paragraph)
    }
    @Test fun fullArticlePreservesOrderAndCanReplay() {
        val queue = PlaybackQueue(listOf(0, 1, 2)); queue.ended(); assertEquals(1, queue.paragraph)
        queue.ended(); queue.ended(); assertTrue(queue.completed); queue.resume(); assertEquals(0, queue.paragraph); assertTrue(queue.desired)
    }
    @Test fun pausedParagraphSelectionDoesNotResume() {
        val queue = PlaybackQueue(listOf(0, 1, 2)); queue.pause(); assertTrue(queue.select(2)); assertFalse(queue.desired); assertFalse(queue.select(3))
    }
    @Test fun pauseAndStopFenceLatePreparation() {
        val fence = SelectionFence(); val pending = fence.next(); fence.next(); assertFalse(fence.accepts(pending)); assertTrue(fence.accepts(fence.epoch))
    }
    @Test fun seekClampsAndRejectsUnknownDuration() { assertEquals(0L, boundedSeek(-10, 100)); assertEquals(100L, boundedSeek(Long.MAX_VALUE, 100)); assertNull(boundedSeek(0, 0)) }
}
