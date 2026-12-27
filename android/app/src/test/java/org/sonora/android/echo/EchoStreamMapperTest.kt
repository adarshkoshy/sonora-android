package org.sonora.android.echo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class EchoStreamMapperTest {
    private val track = EchoRemoteTrack(
        providerId = "sample.provider",
        trackId = "track-42",
        title = "Example",
        artists = listOf("Artist"),
        album = "Album",
        durationMs = 180_000,
        artworkUrl = null
    )
    private val mapper = EchoStreamMapper(setOf("media.example.com"))

    @Test
    fun mapsHttpsProgressiveSourceAndKeepsRequestHeadersScoped() {
        val result = mapper.map(
            track,
            "high",
            EchoHttpSource(
                request = EchoHttpRequest(
                    url = "https://media.example.com/song.mp3",
                    headers = mapOf("Authorization" to "Bearer short-lived"),
                ),
                kind = EchoSourceKind.PROGRESSIVE,
                quality = 320
            )
        )

        assertEquals("echo:sample.provider:track-42", result.trackStableId)
        assertEquals("high", result.sourceId)
        assertEquals(320, result.quality)
        assertEquals("Bearer short-lived", result.headers["Authorization"])
        assertTrue(result.allowedHosts.contains("media.example.com"))
        assertEquals(EchoSourceKind.PROGRESSIVE, result.kind)
    }

    @Test
    fun preservesHlsDashAndLiveMetadata() {
        val hls = mapper.map(
            track, "hls",
            EchoHttpSource(EchoHttpRequest("https://media.example.com/live.m3u8"), EchoSourceKind.HLS, isLive = true)
        )
        val dash = mapper.map(
            track, "dash",
            EchoHttpSource(EchoHttpRequest("https://media.example.com/manifest.mpd"), EchoSourceKind.DASH)
        )

        assertEquals(EchoSourceKind.HLS, hls.kind)
        assertTrue(hls.isLive)
        assertEquals(EchoSourceKind.DASH, dash.kind)
    }

    @Test
    fun allowsBoundedPostBody() {
        val body = Base64.getEncoder().encodeToString("playback-token".toByteArray())
        val result = mapper.map(
            track, "post",
            EchoHttpSource(
                EchoHttpRequest("https://media.example.com/resolve", method = "POST", bodyBase64 = body),
                EchoSourceKind.PROGRESSIVE
            )
        )
        assertEquals("POST", result.method)
        assertEquals(body, result.bodyBase64)
    }

    @Test
    fun rejectsNonHttpsAndUnapprovedHosts() {
        assertThrows(IllegalArgumentException::class.java) {
            mapper.map(track, "http", EchoHttpSource(EchoHttpRequest("http://media.example.com/a"), EchoSourceKind.PROGRESSIVE))
        }
        assertThrows(IllegalArgumentException::class.java) {
            mapper.map(track, "foreign", EchoHttpSource(EchoHttpRequest("https://evil.example/a"), EchoSourceKind.PROGRESSIVE))
        }
    }

    @Test
    fun rejectsUserInfoNonDefaultPortAndFragments() {
        listOf(
            "https://user@media.example.com/a",
            "https://media.example.com:8443/a",
            "https://media.example.com/a#fragment"
        ).forEach { url ->
            assertThrows(IllegalArgumentException::class.java) {
                mapper.map(track, "bad", EchoHttpSource(EchoHttpRequest(url), EchoSourceKind.PROGRESSIVE))
            }
        }
    }

    @Test
    fun rejectsUnsafeHeadersAndHeaderInjection() {
        val unsafe = listOf(
            mapOf("Host" to "attacker.example"),
            mapOf("X-Test" to "ok\r\nAuthorization: stolen")
        )
        unsafe.forEach { headers ->
            assertThrows(IllegalArgumentException::class.java) {
                mapper.map(
                    track, "bad",
                    EchoHttpSource(EchoHttpRequest("https://media.example.com/a", headers), EchoSourceKind.PROGRESSIVE)
                )
            }
        }
    }

    @Test
    fun rejectsBodyOnGetAndOversizedBody() {
        val body = Base64.getEncoder().encodeToString(ByteArray(1024))
        assertThrows(IllegalArgumentException::class.java) {
            mapper.map(
                track, "get-body",
                EchoHttpSource(EchoHttpRequest("https://media.example.com/a", bodyBase64 = body), EchoSourceKind.PROGRESSIVE)
            )
        }
        val smallLimitMapper = EchoStreamMapper(setOf("media.example.com"), maxBodyBytes = 4)
        assertThrows(IllegalArgumentException::class.java) {
            smallLimitMapper.map(
                track, "large",
                EchoHttpSource(
                    EchoHttpRequest("https://media.example.com/a", method = "POST", bodyBase64 = body),
                    EchoSourceKind.PROGRESSIVE
                )
            )
        }
    }

    @Test
    fun stableIdsAreNamespacedAndMetadataIsNotFlattenedIntoLocalTrack() {
        assertEquals("echo:sample.provider:track-42", track.stableId)
        assertFalse(track.stableId == "42")
        assertTrue(track.artists.contains("Artist"))
    }
}
