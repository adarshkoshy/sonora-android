package org.sonora.android.provider

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProviderPlaybackCommandsTest {
    @Test
    fun queueRoundTripContainsOnlyOpaqueIdentityAndDisplayMetadata() {
        val entries = listOf(
            ProviderPlaybackCommands.QueueEntry(
                accountId = "account-1",
                songId = "song-42",
                title = "Track",
                artist = "Artist",
                album = "Album",
                coverArtId = "cover-9"
            )
        )

        val decoded = ProviderPlaybackCommands.decode(ProviderPlaybackCommands.encode(entries))

        assertEquals(entries, decoded)
        val json = ProviderPlaybackCommands.encode(entries)
        assertTrue(json.contains("\"account\""))
        assertTrue(!json.contains("apiKey"))
        assertTrue(!json.contains("https://"))
    }

    @Test
    fun mediaItemsUseCredentialFreeProviderUris() {
        val entries = listOf(
            ProviderPlaybackCommands.QueueEntry("account-1", "song-42", "Track", "Artist", "Album", null)
        )

        val item = ProviderPlaybackCommands.mediaItems(entries).single()

        assertEquals("sonora-provider", item.localConfiguration?.uri?.scheme)
        assertEquals(listOf("account-1", "song-42"), item.localConfiguration?.uri?.pathSegments)
        assertEquals("Track", item.mediaMetadata.title.toString())
    }

    @Test
    fun rejectsOversizedAndInvalidQueues() {
        val oversized = (0..ProviderPlaybackCommands.MAX_QUEUE_SIZE).map {
            ProviderPlaybackCommands.QueueEntry("account", "song-$it", "Track", null, null, null)
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ProviderPlaybackCommands.encode(oversized)
        }
        org.junit.Assert.assertThrows(Exception::class.java) {
            ProviderPlaybackCommands.decode("[{}]")
        }
    }
}
