package org.sonora.android.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Test

class NavidromeCatalogSearchRepositoryTest {
    @Test
    fun mediaIdsAreStableAndNamespacedByAccount() {
        val first = NavidromeCatalogSearchRepository.stableMediaId("home", "42")
        val same = NavidromeCatalogSearchRepository.stableMediaId("home", "42")
        val otherAccount = NavidromeCatalogSearchRepository.stableMediaId("work", "42")

        assertEquals(first, same)
        assertNotEquals(first, otherAccount)
    }

    @Test
    fun lengthPrefixAvoidsAmbiguousAccountAndSongBoundaries() {
        val first = NavidromeCatalogSearchRepository.stableMediaId("a:b", "c")
        val second = NavidromeCatalogSearchRepository.stableMediaId("a", "b:c")
        assertNotEquals(first, second)
    }

    @Test
    fun stableMediaIdRejectsBlankIdentityParts() {
        assertThrows(IllegalArgumentException::class.java) {
            NavidromeCatalogSearchRepository.stableMediaId("", "song")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NavidromeCatalogSearchRepository.stableMediaId("account", "")
        }
    }

    @Test
    fun providerBaseUrlRequiresHttpsAndSupportsReverseProxyPaths() {
        assertEquals("https://music.example.com/music", normalizeNavidromeBaseUrl("https://music.example.com/music/rest/"))
        assertEquals(null, normalizeNavidromeBaseUrl("http://music.example.com"))
        assertEquals(null, normalizeNavidromeBaseUrl("https://user:pass@music.example.com"))
    }

    @Test
    fun accountLocalExceptionDoesNotDiscardOtherProviderResults(): Unit { runBlocking {
        val outcomes = coroutineScope {
            listOf(
                async { isolateProviderSearchTask<String> { error("Keystore unavailable") } },
                async { isolateProviderSearchTask { "track-from-healthy-server" } }
            ).awaitAll()
        }

        assertEquals("Keystore unavailable", outcomes[0].exceptionOrNull()?.message)
        assertEquals("track-from-healthy-server", outcomes[1].getOrNull())
    } }

    @Test
    fun callerCancellationIsNotConvertedToProviderFailure(): Unit {
        assertThrows(CancellationException::class.java) {
            runBlocking {
                isolateProviderSearchTask<String> { throw CancellationException("cancelled") }
            }
        }
    }
}
