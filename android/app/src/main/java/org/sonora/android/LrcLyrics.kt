package org.sonora.android

/**
 * A single timed lyric line parsed from an LRC document.
 *
 * [timeMs] is the playback position in milliseconds after applying the document offset.
 */
data class TimedLyricLine(
    val timeMs: Long,
    val text: String
)

/**
 * Parses standard LRC timestamps without depending on Android or Media3.
 *
 * Supports multiple timestamps on one line, centisecond/millisecond precision,
 * and the optional [offset:] metadata tag. Untimed metadata and malformed lines
 * are ignored rather than being presented as lyrics.
 */
object LrcLyricsParser {
    private val timestampPattern = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?]""")
    private val offsetPattern = Regex("""\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE)

    fun parse(document: String): List<TimedLyricLine> {
        if (document.isBlank()) return emptyList()

        var offsetMs = 0L
        val lines = mutableListOf<TimedLyricLine>()

        document.lineSequence().forEach { rawLine ->
            val line = rawLine.trimStart().removeSuffix("\r")
            offsetPattern.find(line)?.let { match ->
                offsetMs = match.groupValues[1].toLongOrNull() ?: offsetMs
            }

            val timestamps = timestampPattern.findAll(line).toList()
            if (timestamps.isEmpty()) return@forEach

            val text = timestampPattern.replace(line, "").trim()
            if (text.isEmpty()) return@forEach

            timestamps.forEach timestampLoop@ { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: return@timestampLoop
                val seconds = match.groupValues[2].toLongOrNull() ?: return@forEach
                if (seconds !in 0L..59L) return@timestampLoop

                val fraction = match.groupValues[3]
                val fractionMs = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLongOrNull()?.times(100L) ?: 0L
                    2 -> fraction.toLongOrNull()?.times(10L) ?: 0L
                    else -> fraction.toLongOrNull() ?: 0L
                }
                val timestamp = (minutes * 60_000L) + (seconds * 1_000L) + fractionMs + offsetMs
                lines += TimedLyricLine(timestamp.coerceAtLeast(0L), text)
            }
        }

        return lines.sortedBy(TimedLyricLine::timeMs)
    }
}
