package org.sonora.android

import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class RadioM3uTest {
    private fun parse(text: String) = RadioM3u.read(text.byteInputStream())
    private fun encode(rows: List<RadioStation>) = ByteArrayOutputStream().also {
        RadioM3u.write(it, rows)
    }.toString("UTF-8")

    @Test fun matchesDesktopFormatAndPreservesQuotedCommas() {
        val desktop = """
            #EXTM3U
            #EXTINF:-1 tvg-logo="https://example.org/a,b.png",München, Süd
            https://example.org/live?x=1&y=2
            #EXTINF:-1,東京
            http://example.org:8080/radio
        """.trimIndent() + "\n"
        val parsed = parse("\uFEFF" + desktop.replace("\n", "\r\n"))
        assertEquals(listOf("München, Süd", "東京"), parsed.stations.map { it.name })
        assertEquals("https://example.org/a,b.png", parsed.stations.first().logo)
        assertEquals(desktop, encode(parsed.stations))
    }

    @Test fun plainUrlsInvalidRowsAndWebsiteRoundTrip() {
        val result = parse("#EXTM3U\n#EXTINF:-1,Bad\nfile:///local\nhttps://example.org/ok\n")
        assertEquals(1, result.invalid)
        val row = result.stations.single()
        assertEquals(row.address, row.name)
        val extra = row.copy(website = "https://example.org/about", name = "Talk\nRadio")
        val imported = parse(encode(listOf(extra))).stations.single()
        assertEquals(extra.website, imported.website)
        assertEquals("Talk Radio", imported.name)
    }

    @Test fun rejectsHlsAndEmptyLists() {
        listOf("#EXTM3U\n#EXT-X-TARGETDURATION:5\nhttps://example.org/segment.ts", "", "file:///station")
            .forEach { assertThrows(IllegalArgumentException::class.java) { parse(it) } }
    }
}
