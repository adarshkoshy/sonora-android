package org.sonora.android

import java.io.InputStream
import java.io.OutputStream
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal data class StationImport(val stations: List<RadioStation>, val invalid: Int)

internal object RadioM3u {
    private val logoTag = Regex("""(?:^|\s)tvg-logo\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)

    fun read(input: InputStream): StationImport {
        val stations = mutableListOf<RadioStation>()
        var name = ""
        var logo = ""
        var website = ""
        var invalid = 0
        var total = 0
        val reader = input.bufferedReader(Charsets.UTF_8)
        // Bound individual lines too, in case the document picker returns a binary file.
        val buffer = StringBuilder()
        fun accept(raw: String) {
            val line = raw.trim().removePrefix("\uFEFF").trim()
            require(!line.startsWith("#EXT-X-", true)) {
                "This is an HLS stream. Add its URL as a single station instead."
            }
            when {
                line.isEmpty() -> return
                line.startsWith("#EXTINF:", true) -> {
                    var quoted = false
                    val split = line.indexOfFirst {
                        if (it == '"') quoted = !quoted
                        it == ',' && !quoted
                    }
                    name = if (split < 0) "" else line.substring(split + 1).trim()
                    val attributes = if (split < 0) line else line.substring(0, split)
                    logo = logoTag.find(attributes)?.groupValues?.get(1).orEmpty()
                    website = ""
                }
                line.startsWith("#EXTWEB:", true) -> website = line.substringAfter(':').trim()
                line.startsWith('#') -> return
                else -> {
                    val station = runCatching {
                        RadioStation(name = name.ifBlank { line }.take(100), address = line,
                            logo = webLink(logo), website = webLink(website)).validated()
                    }.getOrNull()
                    if (station == null) invalid++ else stations.add(station)
                    name = ""
                    logo = ""
                    website = ""
                }
            }
        }
        while (true) {
            val c = reader.read()
            if (c == -1) break
            require(++total <= 8 * 1024 * 1024 && buffer.length <= 16384 && c != 0) {
                "Choose a text playlist under 8 million characters."
            }
            if (c == 10 || c == 13) {
                if (buffer.isNotEmpty()) accept(buffer.toString())
                buffer.clear()
            } else buffer.append(c.toChar())
        }
        if (buffer.isNotEmpty()) accept(buffer.toString())
        require(stations.isNotEmpty()) { "No HTTP or HTTPS radio stations found in this playlist." }
        return StationImport(stations, invalid)
    }

    private fun webLink(raw: String): String {
        val url = raw.toHttpUrlOrNull() ?: return ""
        return if (url.username.isEmpty() && url.password.isEmpty() && url.toString().length <= 4096)
            url.toString() else ""
    }

    fun write(output: OutputStream, stations: List<RadioStation>) {
        val writer = output.bufferedWriter(Charsets.UTF_8)
        writer.append("#EXTM3U\n")
        for (station in stations) {
            writer.append("#EXTINF:-1")
            if (station.logo.isNotEmpty()) {
                writer.append(" tvg-logo=\"").append(station.logo.replace("\"", "%22")).append('"')
            }
            writer.append(',').append(station.name.replace('\n', ' ').replace('\r', ' ')).append('\n')
            // Desktop ignores extra comment lines. Android can round-trip the website as well.
            if (station.website.isNotEmpty()) writer.append("#EXTWEB:").append(station.website).append('\n')
            writer.append(station.address).append('\n')
        }
        writer.flush()
    }
}
