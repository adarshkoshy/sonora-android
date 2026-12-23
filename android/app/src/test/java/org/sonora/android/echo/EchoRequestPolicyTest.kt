package org.sonora.android.echo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Base64

class EchoRequestPolicyTest {
    private fun candidate() = EchoStreamCandidate(
        trackStableId = "echo:test:1",
        sourceId = "hq",
        url = "https://media.example.com/resolve",
        headers = mapOf("Authorization" to "Bearer secret", "Cookie" to "session=secret"),
        allowedHosts = setOf("media.example.com", "cdn.example.com"),
        method = "POST",
        bodyBase64 = Base64.getEncoder().encodeToString("token".toByteArray()),
        kind = EchoSourceKind.HLS,
        quality = 320,
        title = "HQ",
        isLive = false,
        isVideo = false
    )

    @Test fun rootRequestKeepsMethodHeadersAndBody() {
        val result = EchoRequestPolicy(candidate()).resolve("https://media.example.com/resolve")
        assertEquals("POST", result.method)
        assertEquals("Bearer secret", result.headers["Authorization"])
        assertEquals("session=secret", result.headers["Cookie"])
        assertEquals("token", String(result.body!!))
    }

    @Test fun sameHostChildKeepsHostScopedHeadersButNotRootBody() {
        val result = EchoRequestPolicy(candidate()).resolve("https://media.example.com/audio/segment.ts")
        assertEquals("GET", result.method)
        assertEquals("Bearer secret", result.headers["Authorization"])
        assertNull(result.body)
    }

    @Test fun approvedCdnChildGetsNoRootCredentialsOrBody() {
        val result = EchoRequestPolicy(candidate()).resolve("https://cdn.example.com/audio/segment.ts")
        assertEquals("GET", result.method)
        assertTrue(result.headers.isEmpty())
        assertNull(result.body)
    }

    @Test fun rejectsUnapprovedAndInsecureChildUrls() {
        val policy = EchoRequestPolicy(candidate())
        assertThrows(IllegalArgumentException::class.java) { policy.resolve("https://attacker.example/collect") }
        assertThrows(IllegalArgumentException::class.java) { policy.resolve("http://cdn.example.com/segment.ts") }
    }

    @Test fun rejectsNonDefaultPortsAndUserInfo() {
        val policy = EchoRequestPolicy(candidate())
        assertThrows(IllegalArgumentException::class.java) { policy.resolve("https://cdn.example.com:8443/segment.ts") }
        assertThrows(IllegalArgumentException::class.java) { policy.resolve("https://user@cdn.example.com/segment.ts") }
    }
}
