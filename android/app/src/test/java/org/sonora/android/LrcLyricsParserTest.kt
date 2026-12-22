package org.sonora.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLyricsParserTest {
    @Test
    fun parsesCentisecondAndMillisecondTimestamps() {
        val result = LrcLyricsParser.parse(
            """
            [00:01.2]First line
            [00:02.34]Second line
            [01:03.456]Third line
            """.trimIndent()
        )

        assertEquals(
            listOf(
                TimedLyricLine(1_200L, "First line"),
                TimedLyricLine(2_340L, "Second line"),
                TimedLyricLine(63_456L, "Third line")
            ),
            result
        )
    }

    @Test
    fun expandsMultipleTimestampsOnOneLine() {
        val result = LrcLyricsParser.parse("[00:05.00][00:07.50]Repeated lyric")

        assertEquals(
            listOf(
                TimedLyricLine(5_000L, "Repeated lyric"),
                TimedLyricLine(7_500L, "Repeated lyric")
            ),
            result
        )
    }

    @Test
    fun appliesPositiveAndNegativeOffsetsAndSortsLines() {
        val positive = LrcLyricsParser.parse(
            """
            [offset:+500]
            [00:02.00]Later
            [00:01.00]Earlier
            """.trimIndent()
        )
        assertEquals(1_500L, positive[0].timeMs)
        assertEquals(2_500L, positive[1].timeMs)

        val negative = LrcLyricsParser.parse(
            """
            [offset:-1500]
            [00:01.00]Clamped
            [00:03.00]Audible
            """.trimIndent()
        )
        assertEquals(0L, negative[0].timeMs)
        assertEquals(1_500L, negative[1].timeMs)
    }

    @Test
    fun ignoresMetadataMalformedTimestampsAndUntimedText() {
        val result = LrcLyricsParser.parse(
            """
            [ar:Artist]
            [ti:Title]
            Plain untimed text
            [00:61.00]Invalid seconds
            [00:04.00]Valid
            """.trimIndent()
        )

        assertEquals(listOf(TimedLyricLine(4_000L, "Valid")), result)
    }

    @Test
    fun emptyDocumentReturnsNoLines() {
        assertTrue(LrcLyricsParser.parse("  \n ").isEmpty())
    }
}
