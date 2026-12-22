package org.sonora.android

/**
 * Resolves the current item after invalid persisted queue entries have been filtered out.
 * [restoredIndices] contains each surviving item's original index in the saved queue.
 */
internal object PlaybackQueueRestore {
    fun startIndex(restoredIndices: List<Int>, savedIndex: Int): Int =
        restoredIndices.indexOf(savedIndex).takeIf { it >= 0 } ?: 0
}
