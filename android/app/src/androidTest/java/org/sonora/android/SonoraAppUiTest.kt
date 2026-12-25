package org.sonora.android

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SonoraAppUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun bottomNavigationOpensSettingsAndSessions() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("PLAYBACK & AUDIO").fetchSemanticsNode()
        compose.onNodeWithText("Sleep timer").fetchSemanticsNode()
        compose.onAllNodesWithText("UNAVAILABLE").get(0).fetchSemanticsNode()
        compose.onNodeWithText("Sessions").performClick()
        compose.onNodeWithText("Listen in sync").fetchSemanticsNode()
        compose.onNodeWithText("Session hosting").fetchSemanticsNode()
        compose.onNodeWithText("Requires a session service").fetchSemanticsNode()
    }

    @Test
    fun homeShortcutsOpenTheirMatchingLibrarySections() {
        compose.setContent { SonoraApp(controller = null, hasPermission = true, tracksForTest = emptyList()) }

        compose.onNodeWithText("Favourites").performClick()
        compose.onNodeWithText("0 liked songs").fetchSemanticsNode()

        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Playlists").performClick()
        compose.onNodeWithText("No playlists yet").fetchSemanticsNode()
    }

    @Test
    fun librarySectionsShowSongsAlbumsAndArtists() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            SonoraApp(controller = null, hasPermission = true, tracksForTest = listOf(demoTrack(context)))
        }

        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("1 songs").fetchSemanticsNode()

        compose.onNodeWithText("Albums").performClick()
        compose.onNodeWithText("Instrumentation").fetchSemanticsNode()

        compose.onNodeWithText("Artists").performClick()
        compose.onNodeWithText("Fixture Artist").fetchSemanticsNode()

        compose.onNodeWithText("Songs").performClick()
        compose.onNodeWithText("Sonora UI Fixture").fetchSemanticsNode()
    }

    @Test
    fun permissionDeniedEmptyLibraryDoesNotPretendToHaveTracks() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Music access needed").fetchSemanticsNode()
        compose.onNodeWithText("Allow audio access to browse music stored on this device.").fetchSemanticsNode()
    }

    @Test
    fun searchAndLibraryShowTheirEmptyStates() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("FIND SOMETHING").fetchSemanticsNode()
        compose.onNodeWithText("Search your library").fetchSemanticsNode()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("no matching track")
        compose.onNodeWithText("No matches").fetchSemanticsNode()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("YOUR COLLECTION").fetchSemanticsNode()
        compose.onNodeWithText("Allow audio access to see your local library.").fetchSemanticsNode()
    }

    @Test
    fun selectedTrackOpensNowPlayingAndQueueDialog() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            SonoraApp(controller = null, hasPermission = true, tracksForTest = listOf(demoTrack(context)))
        }
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("Sonora UI Fixture")
        compose.onAllNodesWithText("Sonora UI Fixture", substring = false).get(1).performClick()
        compose.onNodeWithTag("sonora-mini-player").performClick()
        compose.onNodeWithText("NOW PLAYING").fetchSemanticsNode()
        compose.onNodeWithText("Fixture Artist").fetchSemanticsNode()
        compose.onNodeWithContentDescription("Open queue").performClick()
        compose.onNodeWithText("Up next").fetchSemanticsNode()
        compose.onNodeWithText("Nothing queued.").fetchSemanticsNode()
    }

    @Test
    fun createPlaylistDialogCreatesPlaylist() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("sonora_library", Context.MODE_PRIVATE)
        val playlistName = "Instrumentation UI Test"
        val existingNames = preferences.getStringSet("playlist_names", emptySet()).orEmpty()
        preferences.edit()
            .putStringSet("playlist_names", existingNames - playlistName)
            .remove("playlist_$playlistName")
            .apply()

        compose.setContent {
            SonoraApp(controller = null, hasPermission = true, tracksForTest = emptyList())
        }
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Playlists").performClick()
        compose.onNodeWithContentDescription("Create playlist").performClick()
        compose.onNodeWithText("New playlist").fetchSemanticsNode()
        compose.onNodeWithText("Playlist name").performTextInput(playlistName)
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithText(playlistName).fetchSemanticsNode()
    }

    @Test
    fun capturesLiquidGlassUiScreenshots() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotDirectory = File(context.getExternalFilesDir(null), "ui-screenshots")
        screenshotDirectory.mkdirs()
        screenshotDirectory.listFiles()?.forEach(File::delete)

        compose.setContent {
            SonoraApp(controller = null, hasPermission = true, tracksForTest = listOf(demoTrack(context)))
        }
        captureScreenshot("home", screenshotDirectory)
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("YOUR COLLECTION").fetchSemanticsNode()
        captureScreenshot("library", screenshotDirectory)

        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("Sonora UI Fixture")
        compose.onAllNodesWithText("Sonora UI Fixture", substring = false).get(1).performClick()
        compose.onAllNodesWithText("Sonora UI Fixture", substring = false).get(1).performClick()
        compose.onNodeWithContentDescription("Open now playing").performClick()
        compose.onNodeWithText("NOW PLAYING").fetchSemanticsNode()
        captureScreenshot("now-playing", screenshotDirectory)

        compose.onNodeWithContentDescription("Open queue").performClick()
        compose.onNodeWithText("Up next").fetchSemanticsNode()
        captureScreenshot("queue", screenshotDirectory)
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Close now playing").performClick()

        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Playlists").performClick()
        compose.onNodeWithContentDescription("Create playlist").performClick()
        compose.onNodeWithText("New playlist").fetchSemanticsNode()
        captureScreenshot("playlist-dialog", screenshotDirectory)

        check(screenshotDirectory.listFiles()?.count { it.extension == "png" } == 5) {
            "Expected five UI screenshots in ${screenshotDirectory.absolutePath}"
        }
    }

    private fun captureScreenshot(name: String, directory: File) {
        compose.waitForIdle()
        val bitmap: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("Unable to capture screenshot: $name")
        FileOutputStream(File(directory, "$name.png")).use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                "Unable to encode screenshot: $name"
            }
        }
        bitmap.recycle()
    }

    private fun demoTrack(context: Context) = AudioTrack(
        id = 42L,
        title = "Sonora UI Fixture",
        artist = "Fixture Artist",
        album = "Instrumentation",
        uri = android.net.Uri.parse("content://${context.packageName}.test/audio/42"),
        artworkUri = null,
        durationMs = 180_000L
    )
}
