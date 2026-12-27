package org.sonora.android.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SonoraApiClientTest {
    private val token = "test-token-that-is-long-enough-for-bridge"

    @Test
    fun acceptsHttpsOriginWithBearerToken() {
        val endpoint = SonoraApiClient.validateEndpoint("https://api.example.test/", token)
        assertEquals("https", endpoint.scheme)
        assertEquals("api.example.test", endpoint.host)
    }

    @Test
    fun rejectsPlainHttpEndpoint() {
        assertThrows(IllegalArgumentException::class.java) {
            SonoraApiClient.validateEndpoint("http://api.example.test", token)
        }
    }

    @Test
    fun rejectsRemoteEndpointWithoutBearerToken() {
        assertThrows(IllegalArgumentException::class.java) {
            SonoraApiClient.validateEndpoint("https://api.example.test", null)
        }
    }

    @Test
    fun rejectsShortBearerToken() {
        assertThrows(IllegalArgumentException::class.java) {
            SonoraApiClient.validateEndpoint("https://api.example.test", "short")
        }
    }

    @Test
    fun rejectsEmbeddedCredentialsAndEndpointPaths() {
        assertThrows(IllegalArgumentException::class.java) {
            SonoraApiClient.validateEndpoint("https://user:pass@api.example.test", token)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SonoraApiClient.validateEndpoint("https://api.example.test/proxy", token)
        }
    }
}
