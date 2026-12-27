package org.sonora.android

/**
 * Resolves the current item after invalid persisted queue entries have been filtered out.
 * [restoredIndices] contains each surviving item's original index in the saved queue.
 */
internal object PlaybackQueueRestore {
    fun startIndex(restoredIndices: List<Int>, savedIndex: Int): Int =
        restoredIndices.indexOf(savedIndex).takeIf { it >= 0 } ?: 0

    /**
     * A saved position belongs to the saved current item. If that item could not be
     * restored, start the fallback item from the beginning instead of seeking into it.
     */
    fun startPosition(restoredIndices: List<Int>, savedIndex: Int, savedPosition: Long): Long =
        if (savedIndex in restoredIndices) savedPosition.coerceAtLeast(0L) else 0L
}
