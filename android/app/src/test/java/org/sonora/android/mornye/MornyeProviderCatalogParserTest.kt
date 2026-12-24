package org.sonora.android.mornye

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MornyeProviderCatalogParserTest {
    @Test
    fun parsesAdvertisedProviderAndQualityMetadataInPriorityOrder() {
        val json = """
            [
              {
                "providerId": "provider-b",
                "providerName": "Provider B",
                "priority": 2,
                "qualityOptions": [
                  {"id": "aac", "label": "AAC 256 kbps", "kind": "lossy", "description": "AAC source"}
                ]
              },
              {
                "providerId": "provider-a",
                "providerName": "Provider A",
                "priority": 1,
                "qualityOptions": [
                  {"id": "flac", "label": "FLAC", "kind": "lossless", "description": "Lossless source"}
                ]
              }
            ]
        """.trimIndent()

        val providers = MornyeProviderCatalogParser.parse(json)

        assertEquals(listOf("provider-a", "provider-b"), providers.map { it.id })
        assertEquals("FLAC", providers.first().qualityOptions.single().label)
        assertEquals("lossless", providers.first().qualityOptions.single().kind)
        assertTrue(providers.last().qualityOptions.single().description.contains("AAC"))
    }

    @Test
    fun skipsMalformedProviderAndEmptyQualityEntries() {
        val providers = MornyeProviderCatalogParser.parse(
            """[{}, {"providerId":"valid","qualityOptions":[{"id":"","label":"bad"},{"id":"mp3","label":"MP3"}]}]"""
        )

        assertEquals(1, providers.size)
        assertEquals("mp3", providers.single().qualityOptions.single().id)
    }
}
