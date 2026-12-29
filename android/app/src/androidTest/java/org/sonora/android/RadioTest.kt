package org.sonora.android

import android.content.ComponentName
import android.app.Application
import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

class RadioTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store = RadioStore(context)
    private val dallas = RadioStation(name = "Dallas weather", address = "https://wxradio.org/TX-Dallas-KEC56")
    private val clearwater = RadioStation(name = "Clearwater weather", address = "https://wxradio.org/MN-Clearwater-WNG676")

    private fun waitFor(text: String) = compose.waitUntil(8000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun open(controller: MediaController? = null) {
        compose.setContent { SonoraApp(controller, false) }
        compose.onNodeWithText("Radio").performClick()
        waitFor("Add station")
    }

    private fun add(station: RadioStation) {
        compose.onNodeWithText("Add station").performClick()
        compose.onNodeWithText("Station name").performTextInput(station.name)
        compose.onNodeWithText("Stream URL").performTextInput(station.address)
        compose.onNodeWithText("Save station").performClick()
        compose.waitUntil(8000) {
            compose.onAllNodesWithText("Save station").fetchSemanticsNodes().isEmpty()
        }
        waitFor(station.name)
    }

    @Test fun importsAndExportsM3uWithoutReplacingExistingStations() {
        open()
        compose.onNodeWithText("Import M3U").assertIsDisplayed()
        compose.onNodeWithText("Export M3U").assertExists()
        val before = store.read()
        val file = File.createTempFile("sonora", ".m3u", context.cacheDir)
        val address = "https://example.org/${java.util.UUID.randomUUID()}"
        val uri = Uri.fromFile(file)
        try {
            file.writeText("#EXTM3U\n#EXTINF:-1,Radio One\n$address\n$address\nfile:///bad\n")
            runBlocking(Dispatchers.Main) {
                val model = RadioModel(context.applicationContext as Application)
                suspend fun finish() = withTimeout(5000) {
                    model.state.first { !it.busy }.also { assertNull(it.error) }
                }
                finish()
                model.importPlaylist(uri, null)
                val result = finish()
                assertEquals(before.size + 1, result.stations.size)
                assertEquals(before, result.stations.dropLast(1))
                assertEquals("Radio One", result.stations.last().name)
                model.exportPlaylist(uri)
                finish()
                val exported = file.inputStream().use(RadioM3u::read)
                assertEquals(result.stations.map { it.address }, exported.stations.map { it.address })
                model.importPlaylist(uri, null)
                assertEquals(result.stations, finish().stations)
                model.save(result.stations.last(), true, null) {}
                assertEquals(before, finish().stations)
                model.importPlaylist(uri, null)
                assertEquals(address, finish().stations.last().address)
                assertEquals("Radio One", RadioStore(context).read().last().name)
            }
        } finally {
            file.delete()
            store.read().filter { it.address == address }.forEach { store.update(it, true) }
        }
    }

    @Test fun saveEditAndRemoveStation() {
        val sample = RadioStation(name = "Test radio", address = "https://example.org/${java.util.UUID.randomUUID()}")
        try {
            open()
            add(sample)
            compose.onNodeWithContentDescription("Options for Test radio").performClick()
            compose.onNodeWithText("Edit station").performClick()
            compose.onNode(hasText("Test radio") and hasSetTextAction()).performTextReplacement("Renamed station")
            compose.onNodeWithText("Save station").performClick()
            // The renamed text can still be present in the edit dialog immediately
            // after save. Wait for the station-row action, which only exists once the
            // updated list item has been recomposed.
            compose.waitUntil(8000) {
                compose.onAllNodesWithContentDescription("Options for Renamed station")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Options for Renamed station").performClick()
            compose.onNodeWithText("Remove station").performClick()
            compose.onNodeWithText("Remove").performClick()
            compose.waitUntil(5000) { store.read().none { it.address == sample.address } }
        } finally {
            store.read().filter { it.address == sample.address }.forEach { store.update(it, true) }
        }
    }

    @Test fun validatesInputAndReadsStationLists() {
        assertEquals("https://example.org/audio", stationAddress("#EXTM3U\n#EXTINF:0,Station\nhttps://example.org/audio"))
        assertEquals("https://example.org/audio?a=b", stationAddress("[playlist]\nFile1=https://example.org/audio?a=b"))
        listOf("file:///data/private", "https://user:pass@host.org/audio", "not a stream").forEach { value ->
            assertThrows(IllegalArgumentException::class.java) { dallas.copy(address = value).validated() }
        }
        assertEquals("http://example.org:8000/live", dallas.copy(address = "http://example.org:8000/live").validated().address)
        assertThrows(IllegalArgumentException::class.java) { dallas.copy(name = " ").validated() }
    }

    // Separate instrumentation invocations deliberately exercise process death between saving and tuning.
    @Test fun saveWeatherStations() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("radioLive") == "true")
        open()
        for (entry in listOf(dallas, clearwater)) {
            if (store.read().none { it.address == entry.address }) add(entry)
            assertEquals(entry.name, RadioStore(context).read().single { it.address == entry.address }.name)
        }
        assertThrows(IllegalArgumentException::class.java) { store.update(dallas.copy(id = "duplicate"), false) }
    }

    @Test fun playSavedWeatherStations() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("radioLive") == "true")
        val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
            .buildAsync()
        val player = future.get(10, TimeUnit.SECONDS)
        fun awaitStation(station: RadioStation) {
            compose.waitUntil(30000) {
                compose.runOnUiThread {
                    player.playerError?.let { throw it }
                    player.isPlaying && player.mediaMetadata.title.toString() == station.name && player.currentPosition > 1000
                }
            }
            android.util.Log.i("SonoraRadio", "Playing ${station.name} after restart")
        }
        fun capture(name: String) {
            compose.waitForIdle()
            File(context.getExternalFilesDir(null), "$name.png").outputStream().use {
                instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        try {
            open(player)
            waitFor(dallas.name)
            compose.onNodeWithText(dallas.name).performClick()
            awaitStation(dallas)
            compose.onNodeWithContentDescription("Open now playing").assertIsDisplayed()
            capture("radio-saved")
            compose.onNodeWithContentDescription("Open now playing").performClick()
            compose.onNodeWithText("Live radio").assertIsDisplayed()
            compose.onNodeWithContentDescription("Pause playback").performClick()
            compose.waitUntil(5000) { compose.runOnUiThread { !player.isPlaying } }
            compose.onNodeWithContentDescription("Start playback").performClick()
            awaitStation(dallas)
            compose.onNodeWithContentDescription("Next station").performClick()
            awaitStation(clearwater)
            capture("radio-playing")
        } finally {
            compose.runOnUiThread { player.stop(); player.clearMediaItems(); player.release() }
        }
    }
}
