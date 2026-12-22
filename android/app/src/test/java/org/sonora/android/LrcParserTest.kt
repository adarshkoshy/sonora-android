package org.sonora.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LrcParserTest {
    @Test
    fun parsesHundredthAndMillisecondTimestamps() {
        val document = LrcParser.parse(
            "[00:01.25]First line\n[00:02.345]Second line"
        )

        assertNotNull(document)
        assertEquals(1_250L, document!!.lines[0].startTimeMs)
        assertEquals("First line", document.lines[0].text)
        assertEquals(2_345L, document.lines[1].startTimeMs)
    }

    @Test
    fun expandsMultipleTimestampsAndAppliesPositiveOffset() {
        val document = LrcParser.parse(
            "[offset:+500]\n[00:01.00][00:03.00]Repeated lyric"
        )!!

        assertEquals(
            listOf(1_500L, 3_500L),
            document.lines.map(TimedLyricLine::startTimeMs)
        )
        assertEquals(listOf("Repeated lyric", "Repeated lyric"), document.lines.map(TimedLyricLine::text))
    }

    @Test
    fun clampsNegativeOffsetAndIgnoresMetadataAndMalformedLines() {
        val document = LrcParser.parse(
            "\uFEFF[ti:Example]\n[ar:Artist]\n[offset:-2500]\n[00:01.00]Clamped\n[00:99.00]Invalid"
        )!!

        assertEquals(0L, document.lines.single().startTimeMs)
        assertEquals("Clamped", document.lines.single().text)
    }

    @Test
    fun returnsNullWhenNoTimedLinesExist() {
        assertNull(LrcParser.parse("[ti:No lyrics]\nPlain text without timestamps"))
    }

    @Test
    fun findsActiveLineAtPlaybackPosition() {
        val document = LrcParser.parse(
            "[00:01.00]One\n[00:02.00]Two\n[00:04.00]Four"
        )!!

        assertEquals(-1, document.lineIndexAt(0))
        assertEquals(0, document.lineIndexAt(1_500))
        assertEquals(1, document.lineIndexAt(3_999))
        assertEquals(2, document.lineIndexAt(4_000))
    }

    @Test
    fun preservesSourceClassification() {
        val document = LrcParser.parse("[00:01.00]Line", LyricsSource.EMBEDDED)!!
        assertEquals(LyricsSource.EMBEDDED, document.source)
    }
}
