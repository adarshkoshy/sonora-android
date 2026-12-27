package org.sonora.android.mornye

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MornyeDownloadQueueStoreTest {
    @Test
    fun persistedQueueRoundTripsInFifoOrderWithFallbackPriority() {
        val first = MornyeDownloadCommands.Request(
            requestId = "download-1",
            trackId = "track-1",
            qualityId = "lossless",
            priorityOrder = listOf("provider-a", "provider-b"),
            title = "Track One",
            artist = "Artist",
            album = "Album",
            providerId = "provider-a",
            fileName = "track-one.flac",
        )
        val second = MornyeDownloadCommands.Request(
            requestId = "download-2",
            trackId = "track-2",
            qualityId = "high",
            priorityOrder = listOf("provider-b", "provider-c"),
        )

        val restored = MornyeDownloadQueueStore.decode(
            MornyeDownloadQueueStore.encode(listOf(first, second))
        )

        assertEquals(listOf(first, second), restored)
    }

    @Test
    fun malformedQueueRecordsAreIgnoredWithoutDroppingValidEntries() {
        val valid = MornyeDownloadCommands.Request(
            requestId = "valid",
            trackId = "track",
            qualityId = "standard",
            priorityOrder = listOf("provider"),
        )
        val encoded = MornyeDownloadQueueStore.encode(listOf(valid))
        val mixed = encoded.removeSuffix("]") + """,{"requestId":"broken","trackId":"","qualityId":"x","priorityOrder":["provider"]}]"""

        val restored = MornyeDownloadQueueStore.decode(mixed)

        assertEquals(listOf(valid), restored)
        assertTrue(MornyeDownloadQueueStore.decode("not-json").isEmpty())
    }
}
