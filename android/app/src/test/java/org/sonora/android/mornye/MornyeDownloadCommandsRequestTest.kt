package org.sonora.android.mornye

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MornyeDownloadCommandsRequestTest {
    @Test
    fun generatesUniqueRequestIdsByDefault() {
        val first = MornyeDownloadCommands.Request(
            trackId = "track",
            qualityId = "flac",
            priorityOrder = listOf("provider-a"),
        )
        val second = MornyeDownloadCommands.Request(
            trackId = "track",
            qualityId = "flac",
            priorityOrder = listOf("provider-a"),
        )
        assertNotEquals(first.requestId, second.requestId)
        assertEquals("track", first.trackId)
    }

    @Test
    fun rejectsDuplicateProviderPriority() {
        assertThrows(IllegalArgumentException::class.java) {
            MornyeDownloadCommands.Request(
                trackId = "track",
                qualityId = "flac",
                priorityOrder = listOf("provider-a", "provider-a"),
            )
        }
    }

    @Test
    fun rejectsBlankRequestId() {
        assertThrows(IllegalArgumentException::class.java) {
            MornyeDownloadCommands.Request(
                trackId = "track",
                qualityId = "flac",
                priorityOrder = listOf("provider-a"),
                requestId = " ",
            )
        }
    }
}
