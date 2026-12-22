package org.sonora.android

/**
 * A single timed lyric cue. [startTimeMs] is always non-negative and sorted
 * ascending within a [LyricsDocument].
 */
data class TimedLyricLine(
    val startTimeMs: Long,
    val text: String
)

enum class LyricsSource {
    EMBEDDED,
    SIDECAR_LRC,
    PROVIDER
}

data class LyricsDocument(
    val source: LyricsSource,
    val lines: List<TimedLyricLine>
) {
    init {
        require(lines.zipWithNext().all { (a, b) -> a.startTimeMs <= b.startTimeMs }) {
            "Lyric lines must be ordered by start time"
        }
    }

    fun lineIndexAt(positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (lines[middle].startTimeMs <= positionMs) {
                result = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return result
    }
}

/** Parses common timestamped LRC files, including multiple timestamps per line. */
object LrcParser {
    private val timestamp = Regex("""\[(\d{1,}):(\d{2})(?:\.(\d{1,3}))?]""")
    private val offset = Regex("""\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE)

    fun parse(
        content: String,
        source: LyricsSource = LyricsSource.SIDECAR_LRC
    ): LyricsDocument? {
        val normalized = content.removePrefix("\uFEFF")
        val offsetMs = offset.findAll(normalized).lastOrNull()
            ?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val result = mutableListOf<TimedLyricLine>()

        normalized.lineSequence().forEach lineLoop@ { rawLine ->
            val matches = timestamp.findAll(rawLine).toList()
            if (matches.isEmpty()) return@forEach
            val textStart = matches.last().range.last + 1
            val lyricText = rawLine.substring(textStart).trim()
            matches.forEach timestampLoop@ { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: return@timestampLoop
                val seconds = match.groupValues[2].toLongOrNull() ?: return@forEach
                if (seconds !in 0..59) return@timestampLoop
                val fraction = match.groupValues[3]
                val millis = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLongOrNull()?.times(100L) ?: 0L
                    2 -> fraction.toLongOrNull()?.times(10L) ?: 0L
                    else -> fraction.take(3).toLongOrNull() ?: 0L
                }
                val time = (minutes * 60_000L + seconds * 1_000L + millis + offsetMs)
                    .coerceAtLeast(0L)
                result += TimedLyricLine(time, lyricText)
            }
        }

        if (result.isEmpty()) return null
        return LyricsDocument(source, result.sortedBy(TimedLyricLine::startTimeMs))
    }
}

/** Repository boundary kept independent of Compose and playback implementation. */
interface LyricsRepository {
    suspend fun getLyrics(track: AudioTrack): LyricsDocument?
}

/** Small process-local LRU cache; callers remain responsible for source invalidation. */
class CachingLyricsRepository(
    private val delegate: LyricsRepository,
    private val maxEntries: Int = 64
) : LyricsRepository {
    init {
        require(maxEntries > 0)
    }

    private val cache = object : LinkedHashMap<Long, LyricsDocument?>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, LyricsDocument?>?): Boolean =
            size > maxEntries
    }

    override suspend fun getLyrics(track: AudioTrack): LyricsDocument? {
        synchronized(cache) {
            if (cache.containsKey(track.id)) return cache[track.id]
        }
        val loaded = delegate.getLyrics(track)
        synchronized(cache) { cache[track.id] = loaded }
        return loaded
    }

    fun invalidate(trackId: Long) {
        synchronized(cache) { cache.remove(trackId) }
    }

    fun clear() {
        synchronized(cache) { cache.clear() }
    }
}
