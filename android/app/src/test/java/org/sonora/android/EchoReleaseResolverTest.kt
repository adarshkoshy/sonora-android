package org.sonora.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EchoReleaseResolverTest {
    private val digest = "a".repeat(64)

    @Test
    fun acceptsOnlyGithubLatestReleaseApiEndpoint() {
        assertTrue(isSupportedEchoReleaseEndpoint(
            "https://api.github.com/repos/owner/repo/releases/latest"
        ))
        assertFalse(isSupportedEchoReleaseEndpoint(
            "https://example.org/repos/owner/repo/releases/latest"
        ))
        assertFalse(isSupportedEchoReleaseEndpoint(
            "http://api.github.com/repos/owner/repo/releases/latest"
        ))
        assertFalse(isSupportedEchoReleaseEndpoint(
            "https://api.github.com/repos/owner/repo/releases"
        ))
        assertFalse(isSupportedEchoReleaseEndpoint(
            "https://api.github.com:8443/repos/owner/repo/releases/latest"
        ))
        assertFalse(isSupportedEchoReleaseEndpoint(
            "https://api.github.com/repos/owner/repo/releases/latest#fragment"
        ))
        assertFalse(isSupportedEchoReleaseEndpoint(
            "https://api.github.com/repos/owner/repo/releases/latest?token=x"
        ))
    }

    @Test
    fun returnsOnlyBoundedHttpsPackageAssetsWithSha256Digest() {
        val json = """
            {
              "tag_name": "v1.2.3",
              "assets": [
                {
                  "name": "music.eapk",
                  "browser_download_url": "https://github.com/owner/repo/releases/download/v1.2.3/music.eapk",
                  "size": 1024,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "query.eapk",
                  "browser_download_url": "https://github.com/owner/repo/releases/download/v1.2.3/query.eapk?token=x",
                  "size": 1024,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "fragment.apk",
                  "browser_download_url": "https://github.com/owner/repo/releases/download/v1.2.3/fragment.apk#part",
                  "size": 1024,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "alternate-port.eapk",
                  "browser_download_url": "https://github.com:8443/owner/repo/releases/download/v1.2.3/alternate-port.eapk",
                  "size": 1024,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "source.zip",
                  "browser_download_url": "https://github.com/owner/repo/releases/download/v1.2.3/source.zip",
                  "size": 2048,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "unverified.apk",
                  "browser_download_url": "https://github.com/owner/repo/releases/download/v1.2.3/unverified.apk",
                  "size": 1024
                },
                {
                  "name": "oversized.eapk",
                  "browser_download_url": "https://github.com/owner/repo/releases/download/v1.2.3/oversized.eapk",
                  "size": 104857601,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "bad-host.eapk",
                  "browser_download_url": "https://evil.example/package.eapk",
                  "size": 1024,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "not-a-release-path.eapk",
                  "browser_download_url": "https://github.com/owner/repo/blob/main/not-a-release-path.eapk",
                  "size": 1024,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "../traversal.eapk",
                  "browser_download_url": "https://github.com/owner/repo/releases/download/v1.2.3/traversal.eapk",
                  "size": 1024,
                  "digest": "sha256:$digest"
                }
              ]
            }
        """.trimIndent()

        val assets = parseEchoReleaseAssets(json, "https://api.github.com/repos/owner/repo/releases/latest")
        assertEquals(1, assets.size)
        assertEquals("music.eapk", assets.single().name)
        assertEquals("v1.2.3", assets.single().tag)
        assertEquals(digest, assets.single().sha256)
        assertTrue(assets.single().isDigestPinned)
    }


    @Test
    fun rejectsAssetsFromDifferentRepositoryOrReleaseTag() {
        val json = """
            {
              "tag_name": "v1.2.3",
              "assets": [
                {"name":"other.eapk","browser_download_url":"https://github.com/attacker/other/releases/download/v1.2.3/other.eapk","size":1024,"digest":"sha256:$digest"},
                {"name":"wrong-tag.eapk","browser_download_url":"https://github.com/owner/repo/releases/download/v9.9.9/wrong-tag.eapk","size":1024,"digest":"sha256:$digest"},
                {"name":"right.eapk","browser_download_url":"https://github.com/owner/repo/releases/download/v1.2.3/right.eapk","size":1024,"digest":"sha256:$digest"}
              ]
            }
        """.trimIndent()

        val assets = parseEchoReleaseAssets(
            json, "https://api.github.com/repos/owner/repo/releases/latest"
        )
        assertEquals(listOf("right.eapk"), assets.map { it.name })
    }

    @Test
    fun assetRemainsBoundToTheExactSelectedCatalogEndpointAtInstallTime() {
        val asset = EchoReleaseAsset(
            tag = "v1.2.3",
            name = "deezer.eapk",
            downloadUrl = "https://github.com/owner/repo/releases/download/v1.2.3/deezer.eapk",
            sizeBytes = 1024,
            sha256 = digest,
        )
        assertTrue(isEchoReleaseAssetBoundToEndpoint(
            asset, "https://api.github.com/repos/owner/repo/releases/latest"
        ))
        assertFalse(isEchoReleaseAssetBoundToEndpoint(
            asset, "https://api.github.com/repos/other/repo/releases/latest"
        ))
        assertFalse(isEchoReleaseAssetBoundToEndpoint(
            asset, "https://api.github.com/repos/owner/other/releases/latest"
        ))
        assertFalse(isEchoReleaseAssetBoundToEndpoint(
            asset, "https://api.github.com/repos/owner/repo/releases/latest?token=x"
        ))
        assertFalse(isEchoReleaseAssetBoundToEndpoint(
            asset.copy(downloadUrl = "https://github.com/owner/repo/releases/download/v9.9.9/deezer.eapk"),
            "https://api.github.com/repos/owner/repo/releases/latest"
        ))
    }

    @Test
    fun emptyOrMalformedReleaseDoesNotProduceInstallableAssets() {
        assertTrue(parseEchoReleaseAssets("""{"tag_name":"v1","assets":[]}""", "https://api.github.com/repos/owner/repo/releases/latest").isEmpty())
        assertTrue(parseEchoReleaseAssets("""{"assets":[]}""", "https://api.github.com/repos/owner/repo/releases/latest").isEmpty())
    }
}
