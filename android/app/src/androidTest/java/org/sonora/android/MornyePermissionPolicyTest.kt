package org.sonora.android

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MornyePermissionPolicyTest {
    @Test
    fun parsesMornyePermissionsObjectAndScopesNetworkAccess() {
        val review = MornyePermissionPolicy.parseManifest(
            JSONObject(
                """{
                    "name":"sample-provider",
                    "permissions":{
                        "network":["api.example.test","cdn.example.test"],
                        "storage":true,
                        "file":true,
                        "allowHttp":false
                    }
                }"""
            )
        )

        val network = review.requests.single { it.id == "network.request" }
        assertEquals(MornyeCapability.NETWORK_REQUEST, network.supportedCapability)
        assertEquals(listOf("api.example.test", "cdn.example.test"), network.allowedHosts)
        assertTrue(network.description!!.contains("api.example.test"))
        assertEquals(MornyeCapability.STORAGE, review.requests.single { it.id == "storage" }.supportedCapability)
        assertEquals(MornyeCapability.FILE, review.requests.single { it.id == "file" }.supportedCapability)
        assertTrue(review.unsupported.isEmpty())
    }

    @Test
    fun globalWildcardNetworkPermissionIsRecognizedForNativeMornyePolicy() {
        val review = MornyePermissionPolicy.parseManifest(
            JSONObject("""{"permissions":{"network":["*"]}}""")
        )

        val network = review.requests.single()
        assertEquals("network.request", network.id)
        assertEquals(MornyeCapability.NETWORK_REQUEST, network.supportedCapability)
        assertTrue(network.description!!.contains("any public host"))
    }

    @Test
    fun wildcardSubdomainsAreSupportedButDoNotMatchTheApexDomain() {
        val review = MornyePermissionPolicy.parseManifest(
            JSONObject("""{"permissions":{"network":["*.example.test"]}}""")
        )
        val network = review.requests.single()
        assertEquals(MornyeCapability.NETWORK_REQUEST, network.supportedCapability)
        assertTrue(MornyeNetworkPolicy.isUrlAllowed(
            "https://api.example.test/v1", setOf("*.example.test")
        ))
        assertFalse(MornyeNetworkPolicy.isUrlAllowed(
            "https://example.test/v1", setOf("*.example.test")
        ))
        assertFalse(MornyeNetworkPolicy.isUrlAllowed(
            "https://evil-example.test/v1", setOf("*.example.test")
        ))
    }

    @Test
    fun unknownPermissionIdentifiersRemainUnsupported() {
        val review = MornyePermissionPolicy.parseManifest(
            JSONObject("""{"permissions":["device.admin","catalog.read"]}""")
        )

        assertNotNull(review.requests.single { it.id == "catalog.read" }.supportedCapability)
        assertNull(review.requests.single { it.id == "device.admin" }.supportedCapability)
        assertFalse(review.unsupported.isEmpty())
    }

    @Test
    fun networkUrlRequiresHttpsAndExactHost() {
        val allowed = setOf("api.example.test", "cdn.example.test")
        assertTrue(MornyeNetworkPolicy.isUrlAllowed("https://api.example.test/v1", allowed))
        assertTrue(MornyeNetworkPolicy.isUrlAllowed("https://API.EXAMPLE.TEST:443/v1", allowed))
        assertFalse(MornyeNetworkPolicy.isUrlAllowed("http://api.example.test/v1", allowed))
        assertFalse(MornyeNetworkPolicy.isUrlAllowed("https://evil.example.test/v1", allowed))
        assertFalse(MornyeNetworkPolicy.isUrlAllowed("https://api.example.test.evil.test/v1", allowed))
    }

    @Test
    fun networkUrlRejectsCredentialsNonstandardPortsAndLocalTargets() {
        val allowed = setOf("api.example.test", "localhost", "127.0.0.1")
        assertFalse(MornyeNetworkPolicy.isUrlAllowed("https://user:pass@api.example.test/", allowed))
        assertFalse(MornyeNetworkPolicy.isUrlAllowed("https://api.example.test:8443/", allowed))
        assertFalse(MornyeNetworkPolicy.isUrlAllowed("https://localhost/", allowed))
        assertFalse(MornyeNetworkPolicy.isUrlAllowed("https://127.0.0.1/", allowed))
        assertFalse(MornyeNetworkPolicy.isUrlAllowed("file:///etc/passwd", allowed))
    }
}
