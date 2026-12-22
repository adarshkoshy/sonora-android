package org.sonora.android.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavidromeConfigurationTest {
    @Test
    fun acceptsHttpsServerAndReverseProxyBasePath() {
        assertEquals("https://music.example.com", normalizeNavidromeBaseUrl("https://music.example.com/"))
        assertEquals("https://music.example.com/music", normalizeNavidromeBaseUrl(" https://music.example.com/music/rest/ "))
    }

    @Test
    fun rejectsCleartextAndCredentialBearingServerUrls() {
        assertNull(normalizeNavidromeBaseUrl("http://music.example.com"))
        assertNull(normalizeNavidromeBaseUrl("https://user:password@music.example.com"))
        assertNull(normalizeNavidromeBaseUrl("https://music.example.com?apiKey=secret"))
        assertNull(normalizeNavidromeBaseUrl("https://music.example.com/#fragment"))
        assertNull(normalizeNavidromeBaseUrl("not a URL"))
    }

    @Test
    fun providerFailuresExposeNoCredentialField() {
        val failure = ProviderResult.Failure(ProviderError.Authentication("Invalid API key"))
        assertEquals("Invalid API key", failure.error.message)
    }
}
