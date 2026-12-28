package org.sonora.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionCatalogParserTest {
    @Test
    fun parsesMornyeRegistryWithDisplayMetadataAndPinnedSflxPackages() {
        val entries = readIndex(
            "https://raw.githubusercontent.com/mornyeapp/Mornye-Extension/main/registry.json",
            """
            {
              "version": 1,
              "extensions": [{
                "id": "spotify-web",
                "name": "spotify-web",
                "display_name": "Spotify Web",
                "version": "1.10.10",
                "description": "Metadata provider",
                "download_url": "extensions/spotify-web.sflx",
                "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "category": "integration",
                "tags": ["spotify", "metadata"],
                "min_app_version": "4.3.0"
              }]
            }
            """.trimIndent()
        )

        assertEquals(1, entries.size)
        assertEquals("Spotify Web", entries.single().name)
        assertEquals("mornye", entries.single().sourceKind)
        assertEquals("integration", entries.single().category)
        assertEquals("1.10.10", entries.single().version)
        assertEquals("4.3.0", entries.single().minAppVersion)
        assertEquals(listOf("spotify", "metadata"), entries.single().tags)
        assertEquals("a".repeat(64), entries.single().digest)
        assertTrue(entries.single().packageUrl.endsWith("spotify-web.sflx"))
    }

    @Test
    fun parsesEchoTopLevelArrayAsReleaseMetadataNotDirectPackage() {
        val entries = readIndex(
            "https://raw.githubusercontent.com/itsmechinmoy/echo-extensions/main/echo_extensions.json",
            """
            [{
              "id": "echodown",
              "type": "misc",
              "name": "Downloader",
              "subtitle": "Download your music with Echo",
              "iconUrl": "https://example.org/icon.png",
              "url": "https://github.com/example/echo-downloader",
              "updateUrl": "https://api.github.com/repos/example/echo-downloader/releases/latest"
            }]
            """.trimIndent()
        )

        assertEquals(1, entries.size)
        assertEquals("Downloader", entries.single().name)
        assertEquals("echo", entries.single().sourceKind)
        assertEquals("misc", entries.single().category)
        assertEquals("Download your music with Echo", entries.single().description)
        assertEquals("https://example.org/icon.png", entries.single().iconUrl)
        assertEquals(
            "https://api.github.com/repos/example/echo-downloader/releases/latest",
            entries.single().releaseMetadataUrl
        )
        assertTrue(entries.single().packageUrl.isBlank())
        assertTrue(entries.single().digest.isBlank())
    }

    @Test
    fun rejectsNonHttpsPackageAndMalformedDigest() {
        val entries = readIndex(
            "https://example.org/registry.json",
            """
            {"extensions":[
              {"id":"bad-url","download_url":"http://example.org/a.sflx","sha256":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"},
              {"id":"bad-hash","download_url":"https://example.org/b.sflx","sha256":"not-a-hash"}
            ]}
            """.trimIndent()
        )
        assertTrue(entries.isEmpty())
    }
}
