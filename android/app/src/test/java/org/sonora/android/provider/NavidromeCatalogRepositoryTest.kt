package org.sonora.android.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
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
        assertTrue(uri.startsWith("sonora-provider:"))
        assertTrue(uri.contains("home-account"))
        assertTrue(uri.contains("song-42"))
        assertTrue(!uri.contains("apiKey"))
        assertTrue(!uri.contains("secret"))
    }

    @Test
    fun streamRequestUsesHttpsPostEndpointAndKeepsCredentialOutOfUrl() {
        val opaque = ProviderStreamRequestFactory.opaqueUri("home", "song")
        val request = ProviderStreamRequestFactory.create(
            opaque, "https://music.example.com/music", "private-api-key"
        ) ?: error("Expected a valid stream request")

        assertEquals("https://music.example.com/music/rest/stream", request.uri.toString())
        val body = request.body.toString(Charsets.UTF_8)
        assertTrue(body.contains("apiKey=private-api-key"))
        assertTrue(body.contains("format=raw"))
        assertTrue(!body.contains("&f=raw"))
        assertTrue(!request.uri.toString().contains("private-api-key"))
    }

    @Test
    fun decoratedOpaqueUrisAreRejected() {
        val decorated = android.net.Uri.parse("sonora-provider:/home/song?apiKey=leak")
        assertNull(
            ProviderStreamRequestFactory.create(decorated, "https://music.example.com", "private-api-key")
        )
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
