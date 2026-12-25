package org.sonora.android.mornye

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MornyeDownloadCommandsTest {
    @Test
    fun acceptsUniqueProviderPriorityAndExplicitRequestId() {
        val request = MornyeDownloadCommands.Request(
            trackId = "track-123",
            qualityId = "flac",
            priorityOrder = listOf("provider-a", "provider-b"),
            requestId = "request-123",
            providerId = "provider-a",
        )
        assertEquals("request-123", request.requestId)
        assertEquals(listOf("provider-a", "provider-b"), request.priorityOrder)
    }

    @Test
    fun rejectsBlankTrackOrQualityIds() {
        assertThrows(IllegalArgumentException::class.java) {
            MornyeDownloadCommands.Request(" ", "flac", listOf("provider-a"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            MornyeDownloadCommands.Request("track-123", " ", listOf("provider-a"))
        }
    }

    @Test
    fun rejectsEmptyOrDuplicateProviderPriority() {
        assertThrows(IllegalArgumentException::class.java) {
            MornyeDownloadCommands.Request("track-123", "flac", emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            MornyeDownloadCommands.Request("track-123", "flac", listOf("provider-a", "provider-a"))
        }
    }
}
