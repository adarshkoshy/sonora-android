package org.sonora.android.provider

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

    @Test
    fun acceptsPayloadAtExactUtf8ByteLimit() {
        val entries = entriesAtPayloadSize(ProviderPlaybackCommands.MAX_QUEUE_JSON_BYTES)

        val json = ProviderPlaybackCommands.encode(entries)

        assertEquals(ProviderPlaybackCommands.MAX_QUEUE_JSON_BYTES, json.toByteArray(Charsets.UTF_8).size)
        assertEquals(entries, ProviderPlaybackCommands.decode(json))
    }

    @Test
    fun rejectsPayloadOneByteOverUtf8ByteLimit() {
        val entries = entriesAtPayloadSize(ProviderPlaybackCommands.MAX_QUEUE_JSON_BYTES + 1)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ProviderPlaybackCommands.encode(entries)
        }
    }

    @Test
    fun rejectsSingleOversizedMetadataField() {
        val entry = ProviderPlaybackCommands.QueueEntry(
            accountId = "account",
            songId = "song",
            title = "x".repeat(ProviderPlaybackCommands.MAX_TITLE_BYTES + 1),
            artist = null,
            album = null,
            coverArtId = null
        )

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ProviderPlaybackCommands.encode(listOf(entry))
        }
    }

    @Test
    fun rejectsOversizedDecodeInputBeforeJsonParsing() {
        val oversizedInvalidJson = "!".repeat(ProviderPlaybackCommands.MAX_QUEUE_JSON_BYTES + 1)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ProviderPlaybackCommands.decode(oversizedInvalidJson)
        }
    }

    private fun entriesAtPayloadSize(targetBytes: Int): List<ProviderPlaybackCommands.QueueEntry> {
        val count = 40
        val base = List(count) {
            ProviderPlaybackCommands.QueueEntry("a", "s", "x", null, null, null)
        }
        var remaining = targetBytes -
            ProviderPlaybackCommands.encode(base).toByteArray(Charsets.UTF_8).size
        require(remaining in 0..(count * (ProviderPlaybackCommands.MAX_TITLE_BYTES - 1)))

        return base.map { entry ->
            val extraTitleBytes = minOf(remaining, ProviderPlaybackCommands.MAX_TITLE_BYTES - 1)
            remaining -= extraTitleBytes
            entry.copy(title = "x".repeat(1 + extraTitleBytes))
        }.also {
            assertEquals(0, remaining)
        }
    }
}
