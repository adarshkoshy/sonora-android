package org.sonora.android

/** One entry from an extended M3U playlist. Locations are preserved verbatim. */
data class M3uEntry(
    val location: String,
    val title: String? = null,
    val durationSeconds: Long? = null
)

/**
 * Bounded, dependency-free M3U/M3U8 text codec.
 *
 * It parses playlist metadata only. Callers must resolve locations through MediaStore
 * or SAF; this codec never opens paths, network URLs, or media content itself.
 */
object M3uPlaylistCodec {
    const val MAX_DOCUMENT_CHARS = 1_048_576
    const val MAX_ENTRIES = 10_000
    const val MAX_LINE_CHARS = 4_096

    private val extInfPattern = Regex("""^#EXTINF:([+-]?\d+),(.*)$""")

    fun parse(document: String): List<M3uEntry> {
        require(document.length <= MAX_DOCUMENT_CHARS) { "Playlist exceeds the 1 MiB text limit" }
        val entries = mutableListOf<M3uEntry>()
        var pendingTitle: String? = null
        var pendingDuration: Long? = null

        document.removePrefix("\uFEFF").lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.equals("#EXTM3U", ignoreCase = true)) return@forEach
            require(line.length <= MAX_LINE_CHARS) { "Playlist line exceeds the supported length" }
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val match = extInfPattern.matchEntire(line)
                if (match != null) {
                    val rawDuration = match.groupValues[1].toLongOrNull()
                    pendingDuration = rawDuration?.takeIf { it >= 0L }
                    pendingTitle = match.groupValues[2].trim().takeIf(String::isNotEmpty)
                } else {
                    pendingDuration = null
                    pendingTitle = null
                }
                return@forEach
            }
            if (line.startsWith("#")) return@forEach
            require(line.none { it.isISOControl() }) { "Playlist location contains control characters" }
            entries += M3uEntry(
                location = line,
                title = pendingTitle,
                durationSeconds = pendingDuration
            )
            pendingTitle = null
            pendingDuration = null
            require(entries.size <= MAX_ENTRIES) { "Playlist contains too many entries" }
        }
        return entries
    }

    fun serialize(entries: List<M3uEntry>): String {
        require(entries.size <= MAX_ENTRIES) { "Playlist contains too many entries" }
        return buildString {
            append("#EXTM3U\n")
            entries.forEach { entry ->
                val location = entry.location.trim()
                require(location.isNotEmpty()) { "Playlist location must not be blank" }
                require(location.length <= MAX_LINE_CHARS) { "Playlist location exceeds the supported length" }
                require(location.none { it.isISOControl() }) { "Playlist location contains control characters" }
                val title = entry.title?.replace('\n', ' ')?.replace('\r', ' ')?.trim()
                if (title != null) {
                    append("#EXTINF:")
                    append(entry.durationSeconds?.takeIf { it >= 0L } ?: -1L)
                    append(',')
                    append(title)
                    append('\n')
                }
                append(location)
                append('\n')
            }
        }.also {
            require(it.length <= MAX_DOCUMENT_CHARS) { "Serialized playlist exceeds the 1 MiB text limit" }
        }
    }
}
