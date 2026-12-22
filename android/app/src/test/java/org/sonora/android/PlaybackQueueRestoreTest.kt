package org.sonora.android

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackQueueRestoreTest {
    @Test
    fun keepsCurrentItemWhenEarlierSavedEntriesAreFiltered() {
        assertEquals(1, PlaybackQueueRestore.startIndex(listOf(0, 2, 3), savedIndex = 2))
    }

    @Test
    fun fallsBackToFirstRestoredItemWhenSavedCurrentItemIsMissing() {
        assertEquals(0, PlaybackQueueRestore.startIndex(listOf(1, 3), savedIndex = 2))
    }

    @Test
    fun emptyQueueUsesSafeZeroIndex() {
        assertEquals(0, PlaybackQueueRestore.startIndex(emptyList(), savedIndex = 4))
    }

    @Test
    fun keepsPositionWhenSavedCurrentItemIsRestored() {
        assertEquals(12_500L, PlaybackQueueRestore.startPosition(listOf(0, 2), 2, 12_500L))
    }

    @Test
    fun resetsPositionWhenSavedCurrentItemIsMissing() {
        assertEquals(0L, PlaybackQueueRestore.startPosition(listOf(0, 2), 1, 12_500L))
    }

    @Test
    fun clampsNegativeSavedPositionToZero() {
        assertEquals(0L, PlaybackQueueRestore.startPosition(listOf(0), 0, -1L))
    }
}
