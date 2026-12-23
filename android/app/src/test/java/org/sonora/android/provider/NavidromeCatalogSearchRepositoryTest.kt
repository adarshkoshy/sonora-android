package org.sonora.android.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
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
}
