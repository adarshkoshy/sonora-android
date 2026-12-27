package org.sonora.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uPlaylistCodecTest {
    @Test
    fun parsesExtendedEntriesAndPreservesUriLocations() {
        val entries = M3uPlaylistCodec.parse(
            "\uFEFF#EXTM3U\r\n#EXTINF:215,Artist - Song\r\ncontent://media/external/audio/media/42\r\n"
        )
        assertEquals(1, entries.size)
        assertEquals("Artist - Song", entries.single().title)
        assertEquals(215L, entries.single().durationSeconds)
        assertEquals("content://media/external/audio/media/42", entries.single().location)
    }

    @Test
    fun parsesPlainAndRelativeEntries() {
        val entries = M3uPlaylistCodec.parse("#EXTM3U\nMusic/track one.mp3\n../Other/song.flac\n")
        assertEquals(listOf("Music/track one.mp3", "../Other/song.flac"), entries.map { it.location })
        assertNull(entries.first().title)
    }

    @Test
    fun ignoresCommentsAndUnknownMetadata() {
        val entries = M3uPlaylistCodec.parse(
            "#EXTM3U\n#PLAYLIST:Road Trip\n#EXTVLCOPT:network-caching=1000\nhttps://example.test/song.mp3\n"
        )
        assertEquals(1, entries.size)
        assertEquals("https://example.test/song.mp3", entries.single().location)
    }

    @Test
    fun roundTripsExtendedPlaylist() {
        val original = listOf(
            M3uEntry("content://media/1", "Song, One", 123L),
            M3uEntry("relative/song two.flac")
        )
        assertEquals(original, M3uPlaylistCodec.parse(M3uPlaylistCodec.serialize(original)))
    }

    @Test
    fun normalizesUnknownAndNegativeDurationsToMinusOne() {
        val serialized = M3uPlaylistCodec.serialize(listOf(M3uEntry("song.mp3", "Song", -4L)))
        assertTrue(serialized.contains("#EXTINF:-1,Song"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedDocuments() {
        M3uPlaylistCodec.parse("x".repeat(M3uPlaylistCodec.MAX_DOCUMENT_CHARS + 1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsControlCharactersInLocations() {
        M3uPlaylistCodec.serialize(listOf(M3uEntry("song.mp3\u0000malicious")))
    }
}
