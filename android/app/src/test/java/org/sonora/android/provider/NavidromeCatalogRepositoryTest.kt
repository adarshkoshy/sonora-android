package org.sonora.android.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavidromeCatalogRepositoryTest {
    @Test
    fun artistAlbumAndSongIdsAreStableAndTypeQualified() {
        val artist = NavidromeCatalogRepository.artistMediaId("home", "42")
        val album = NavidromeCatalogRepository.albumMediaId("home", "42")
        val song = NavidromeCatalogRepository.songMediaId("home", "42")

        assertEquals(artist, NavidromeCatalogRepository.artistMediaId("home", "42"))
        assertNotEquals(artist, album)
        assertNotEquals(album, song)
        assertNotEquals(song, NavidromeCatalogRepository.songMediaId("work", "42"))
    }

    @Test
    fun lengthPrefixPreventsAccountAndRemoteIdBoundaryCollision() {
        val first = NavidromeCatalogRepository.albumMediaId("a:b", "c")
        val second = NavidromeCatalogRepository.albumMediaId("a", "b:c")
        assertNotEquals(first, second)
    }

    @Test
    fun albumQueueUriContainsAccountAndSongButNoCredential() {
        val uri = ProviderStreamRequestFactory.opaqueUri("home-account", "song-42").toString()
        assertTrue(uri.startsWith("sonora-provider://"))
        assertTrue(uri.contains("home-account"))
        assertTrue(uri.contains("song-42"))
        assertTrue(!uri.contains("apiKey"))
        assertTrue(!uri.contains("secret"))
    }

    @Test
    fun idsRejectBlankIdentityParts() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            NavidromeCatalogRepository.artistMediaId("", "artist")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            NavidromeCatalogRepository.albumMediaId("account", "")
        }
    }
}
