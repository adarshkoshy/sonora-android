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

    @Test
    fun resolvesOnlyBoundedEchoPackageAssetsWithPublishedDigest() {
        val endpoint = "https://api.github.com/repos/example/provider/releases/latest"
        val assets = parseEchoReleaseAssets(
            """
            {
              "tag_name": "v1.2.3",
              "assets": [
                {
                  "name": "provider.eapk",
                  "browser_download_url": "https://github.com/example/provider/releases/download/v1.2.3/provider.eapk",
                  "size": 4096,
                  "digest": "sha256:${"a".repeat(64)}"
                },
                {
                  "name": "source.zip",
                  "browser_download_url": "https://github.com/example/provider/releases/download/v1.2.3/source.zip",
                  "size": 2048,
                  "digest": "sha256:${"b".repeat(64)}"
                },
                {
                  "name": "unsigned.apk",
                  "browser_download_url": "https://github.com/example/provider/releases/download/v1.2.3/unsigned.apk",
                  "size": 1024
                }
              ]
            }
            """.trimIndent(),
            endpoint
        )
        assertEquals(1, assets.size)
        assertEquals("provider.eapk", assets.single().name)
        assertTrue(assets.single().isDigestPinned)
    }

    @Test
    fun rejectsUnsafeEchoReleaseMetadataAndAssetUrls() {
        assertTrue(!isSupportedEchoReleaseEndpoint("https://example.org/repos/a/b/releases/latest"))
        assertTrue(!isSupportedEchoReleaseEndpoint("http://api.github.com/repos/a/b/releases/latest"))
        assertTrue(!isSupportedEchoReleaseEndpoint("https://api.github.com/repos/a/b/releases/latest?token=x"))
        val endpoint = "https://api.github.com/repos/example/provider/releases/latest"
        val assets = parseEchoReleaseAssets(
            """
            {
              "tag_name":"v1",
              "assets":[
                {"name":"bad.eapk","browser_download_url":"http://github.com/example/provider/releases/download/v1/bad.eapk","size":100,"digest":"sha256:${"c".repeat(64)}"},
                {"name":"bad.apk","browser_download_url":"https://evil.example/a.apk","size":100,"digest":"sha256:${"d".repeat(64)}"},
                {"name":"huge.eapk","browser_download_url":"https://github.com/example/provider/releases/download/v1/huge.eapk","size":200000000,"digest":"sha256:${"e".repeat(64)}"},
                {"name":"wrong.eapk","browser_download_url":"https://github.com/example/provider/releases/download/v1/wrong.eapk","size":100,"digest":"sha256:not-a-digest"},
                {"name":"unsigned.apk","browser_download_url":"https://github.com/example/provider/releases/download/v1/unsigned.apk","size":100}
              ]
            }
            """.trimIndent(),
            endpoint
        )
        assertTrue(assets.isEmpty())
    }

    @Test
    fun rejectsAssetsFromAnotherRepositoryOrReleaseTag() {
        val assets = parseEchoReleaseAssets(
            """
            {
              "tag_name":"v1",
              "assets":[
                {"name":"other.eapk","browser_download_url":"https://github.com/attacker/repo/releases/download/v1/other.eapk","size":100,"digest":"sha256:${"f".repeat(64)}"},
                {"name":"wrong-tag.eapk","browser_download_url":"https://github.com/example/provider/releases/download/v2/wrong-tag.eapk","size":100,"digest":"sha256:${"f".repeat(64)}"},
                {"name":"valid.eapk","browser_download_url":"https://github.com/example/provider/releases/download/v1/valid.eapk","size":100,"digest":"sha256:${"f".repeat(64)}"}
              ]
            }
            """.trimIndent(),
            "https://api.github.com/repos/example/provider/releases/latest"
        )
        assertEquals(listOf("valid.eapk"), assets.map { it.name })
    }

}
