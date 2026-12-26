package org.sonora.android

import android.app.Application
import androidx.media3.common.MediaItem
import androidx.test.platform.app.InstrumentationRegistry
import dev.brahmkshatriya.echo.common.clients.TrackClient
import dev.brahmkshatriya.echo.common.models.Streamable
import dev.brahmkshatriya.echo.common.models.Track
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.sonora.android.echo.EchoPackage
import java.io.File

/** Opt in on a disposable emulator with -e echoLive true and the two release files in externalFilesDir. */
class EchoReleaseTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    @Test
    fun rejectsUnrecognizedPackage() {
        Assert.assertThrows(IllegalArgumentException::class.java) {
            EchoPackage.install(app, "unrecognized".byteInputStream())
        }
    }

    @Test fun downloadReleases() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("echoLive") == "true")
        EchoPackage.entries.forEach { it.download(app) }
    }

    @Test fun radioBrowser() = checkRelease(EchoPackage.RADIO)
    @Test fun tuneIn() = checkRelease(EchoPackage.TUNE)

    private fun checkRelease(pkg: EchoPackage) {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("echoLive") == "true")
        val file = File(app.getExternalFilesDir(null), "${pkg.id}.eapk")
        file.inputStream().use { EchoPackage.install(app, it, pkg) }
        val extension = pkg.load(app)
        Assert.assertTrue(extension is TrackClient)
        runBlocking {
            val track = Track("probe", "Spoken word")
            Assert.assertEquals(track, (extension as TrackClient).loadTrack(track, false))
            if (pkg == EchoPackage.RADIO) {
                val probe = Streamable.server("https://example.org/probe", 0)
                val response = extension.loadStreamableMedia(probe, false) as Streamable.Media.Server
                Assert.assertEquals(probe.id, response.sources.single().id)
            }
            withContext(Dispatchers.Main) {
                val model = EchoBrowserModel(app)
                suspend fun open(path: List<EchoFolder>): List<MediaItem> {
                    model.browse(path)
                    val result = withTimeout(25000) { model.state.first { !it.loading } }
                    check(result.error == null) { "Failed at $path: ${result.error}" }
                    android.util.Log.i("EchoRelease", "${pkg.label} ${path.lastOrNull()?.title}: ${result.items.size} rows")
                    return result.items
                }
                try {
                    val root = EchoFolder("root", "Extensions")
                    val provider = EchoFolder("root/${pkg.id}", pkg.label)
                    check(open(emptyList()).any { it.mediaId == provider.id })
                    val folders = open(listOf(root, provider))
                    val search = folders.single { it.mediaId.endsWith("/search") }
                    var path = listOf(root, provider, EchoFolder(search.mediaId, "Search", "BBC World Service"))
                    var results = open(path)
                    if (results.none { it.mediaMetadata.isPlayable == true }) {
                        path += EchoFolder(results.first().mediaId, "Stations")
                        results = open(path)
                    }
                    check(results.any { it.mediaMetadata.isPlayable == true })
                    if (InstrumentationRegistry.getArguments().getString("weather") == "true") {
                        val weatherPath = listOf(root, provider, EchoFolder(search.mediaId, "Search", "NOAA Weather Radio"))
                        var stations = open(weatherPath)
                        if (stations.none { it.mediaMetadata.isPlayable == true }) {
                            stations = open(weatherPath + EchoFolder(stations.first().mediaId, "Weather"))
                        }
                        val key = if (pkg == EchoPackage.RADIO) "Dallas" else "Clearwater"
                        val station = stations.first { it.mediaMetadata.title.toString().contains(key, true) }
                        val browser = checkNotNull(model.browser)
                        model.play(station, null)
                        try {
                            withTimeout(25000) {
                                while (!browser.isPlaying || browser.currentPosition < 1000) {
                                    browser.playerError?.let { throw it }
                                    delay(100)
                                }
                            }
                            check(browser.mediaMetadata.title == station.mediaMetadata.title)
                            check(model.state.value.nowPlaying?.title == station.mediaMetadata.title.toString())
                            browser.pause()
                            withTimeout(4000) { while (browser.isPlaying) delay(50) }
                            browser.play()
                            withTimeout(5000) { while (!browser.isPlaying) delay(50) }
                            android.util.Log.i("EchoRelease", "${pkg.label} playing ${browser.mediaMetadata.title} at ${browser.currentPosition} ms")
                        } finally {
                            model.returnToLocal()
                            browser.stop()
                        }
                    }
                } finally {
                    model.browser?.release()
                }
            }
        }
    }
}
