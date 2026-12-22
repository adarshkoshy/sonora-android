package org.sonora.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uLocationTest {
    @Test
    fun normalizesRelativePathsAndSeparators() {
        assertEquals("music/artist/song.mp3", M3uLocation.key("Music\\Artist\\Song.mp3"))
        assertEquals("music/artist/song.mp3", M3uLocation.key("./Music/Artist/Song.mp3"))
    }

    @Test
    fun acceptsLocalFileUris() {
        assertEquals("storage/emulated/0/music/song.mp3", M3uLocation.key("file:///storage/emulated/0/Music/song.mp3"))
        assertEquals("storage/emulated/0/music/my song.mp3", M3uLocation.key("file:///storage/emulated/0/Music/My%20Song.mp3"))
        assertNull(M3uLocation.key("file://%invalid"))
    }

    @Test
    fun rejectsRemoteAndOtherUriSchemes() {
        assertNull(M3uLocation.key("https://example.com/song.mp3"))
        assertNull(M3uLocation.key("http://example.com/song.mp3"))
        assertNull(M3uLocation.key("content://media/external/audio/1"))
        assertNull(M3uLocation.key("ftp://example.com/song.mp3"))
    }

    @Test
    fun rejectsBlankLocations() {
        assertNull(M3uLocation.key("   "))
    }
}
