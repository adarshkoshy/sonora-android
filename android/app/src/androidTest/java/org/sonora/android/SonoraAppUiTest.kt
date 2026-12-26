package org.sonora.android

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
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
        compose.onNodeWithText("PLAYBACK & AUDIO").performScrollTo().assertExists()
        compose.onNodeWithText("Sleep timer").performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("UNAVAILABLE").assertCountEquals(2)
        compose.onNodeWithText("${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Sessions").performScrollTo().performClick()
        compose.onNodeWithText("Listen in sync").assertIsDisplayed()
        compose.onNodeWithText("Session hosting").assertIsDisplayed()
        compose.onNodeWithText("Requires a session service").assertIsDisplayed()
    }

    @Test
    fun echoCanReturnToSettingsWithoutAHost() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Echo extensions").performScrollTo().performClick()
        compose.onNodeWithText("Music from Echo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back from Echo").performClick()
        compose.onNodeWithText("Make it yours").assertIsDisplayed()
    }

    @Test
    fun settingsOpensMornyeProviderAndDownloadControls() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Mornye downloads").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("QUEUE A DOWNLOAD").performScrollTo().assertExists()
        compose.onNodeWithText("DOWNLOAD QUEUE").performScrollTo().assertExists()
        compose.onNodeWithText("Source track ID").performScrollTo().assertExists()
        compose.onNodeWithText("Import extension package").performScrollTo().assertExists()
        // Provider discovery initializes the native Mornye runtime asynchronously.
        // Wait for its empty-catalog state instead of racing the initial loading state.
        compose.waitUntil(timeoutMillis = 35_000) {
            compose.onAllNodesWithText("No active download providers")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("No active download providers").performScrollTo().assertExists()
        compose.onNodeWithContentDescription("Back to settings").performClick()
        // The Settings page header is the stable navigation landmark; the section title
        // is farther down the scrollable content and should be queried after restoration.
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Make it yours")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Make it yours").assertIsDisplayed()
        compose.onNodeWithText("PLAYBACK & AUDIO").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun homeShortcutsOpenTheirMatchingLibrarySections() {
        // Remove only the fixture left by an earlier instrumentation run.
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("sonora_library", Context.MODE_PRIVATE)
        val names = prefs.getStringSet("playlist_names", emptySet()).orEmpty()
        prefs.edit().putStringSet("playlist_names", names - "Instrumentation UI Test").apply()
        compose.setContent { SonoraApp(controller = null, hasPermission = true, tracksForTest = emptyList()) }

        compose.onNodeWithText("Favourites").performClick()
        compose.onNodeWithText("0 liked songs").assertIsDisplayed()

        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Playlists").performClick()
        compose.onNodeWithText("No playlists yet").assertIsDisplayed()
        compose.onNodeWithText("Create playlist").performClick()
        compose.onNodeWithText("New playlist").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
    }

    @Test
    fun librarySectionsShowSongsAlbumsAndArtists() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            SonoraApp(controller = null, hasPermission = true, tracksForTest = listOf(demoTrack(context)))
        }

        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("1 songs").assertIsDisplayed()

        compose.onNodeWithText("Albums").performClick()
        compose.onNodeWithText("Instrumentation").assertIsDisplayed()

        compose.onNodeWithText("Artists").performClick()
        compose.onAllNodesWithText("Fixture Artist")[0].assertIsDisplayed()

        compose.onNodeWithText("Songs").performClick()
        compose.onNodeWithText("Sonora UI Fixture").assertIsDisplayed()
    }

    @Test
    fun permissionDeniedEmptyLibraryDoesNotPretendToHaveTracks() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Music access needed").assertIsDisplayed()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Music access needed").assertIsDisplayed()
        compose.onNodeWithText("Allow audio access to see your local library.").assertIsDisplayed()
    }

    @Test
    fun searchAndLibraryShowTheirEmptyStates() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("FIND SOMETHING").assertIsDisplayed()
        compose.onNodeWithText("Search your library").assertIsDisplayed()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("no matching track")
        compose.onNodeWithText("No matches").assertIsDisplayed()
        compose.onNodeWithText("Clear search").performClick()
        compose.onNodeWithText("Search your library").assertIsDisplayed()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("YOUR COLLECTION").assertIsDisplayed()
        compose.onNodeWithText("Music access needed").assertIsDisplayed()
    }

    @Test
    fun selectedTrackOpensNowPlayingAndQueueDialog() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            SonoraApp(controller = null, hasPermission = true, tracksForTest = listOf(demoTrack(context)))
        }
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("Sonora UI Fixture")
        compose.onAllNodesWithText("Sonora UI Fixture")[1].performClick()
        compose.onNodeWithContentDescription("Open now playing").performClick()
        compose.onNodeWithText("NOW PLAYING").assertIsDisplayed()
        compose.onAllNodesWithText("Fixture Artist")[0].assertIsDisplayed()
        compose.onNodeWithContentDescription("Open queue").performClick()
        compose.onNodeWithText("Up next").assertIsDisplayed()
        compose.onNodeWithText("Nothing queued.").assertIsDisplayed()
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
        compose.onNodeWithText("New playlist").assertIsDisplayed()
        compose.onNodeWithText("Playlist name").performTextInput(playlistName)
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithText(playlistName).assertIsDisplayed()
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
        compose.onNodeWithText("YOUR COLLECTION").assertIsDisplayed()
        captureScreenshot("library", screenshotDirectory)

        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("Sonora UI Fixture")
        compose.onAllNodesWithText("Sonora UI Fixture")[1].performClick()
        compose.onNodeWithContentDescription("Playback progress").assertIsDisplayed()
        captureScreenshot("mini-player", screenshotDirectory)
        compose.onNodeWithContentDescription("Open now playing").performClick()
        compose.onNodeWithText("NOW PLAYING").assertIsDisplayed()
        captureScreenshot("now-playing", screenshotDirectory)

        compose.onNodeWithContentDescription("Open queue").performClick()
        compose.onNodeWithText("Up next").assertIsDisplayed()
        captureScreenshot("queue", screenshotDirectory)
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Close now playing").performClick()

        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Playlists").performClick()
        compose.onNodeWithContentDescription("Create playlist").performClick()
        compose.onNodeWithText("New playlist").assertIsDisplayed()
        captureScreenshot("playlist-dialog", screenshotDirectory)

        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Mornye downloads").performScrollTo().performClick()
        compose.onNodeWithText("QUEUE A DOWNLOAD").assertIsDisplayed()
        captureScreenshot("mornye-downloads", screenshotDirectory)

        compose.onNodeWithContentDescription("Back to settings").performClick()
        compose.onNodeWithText("Echo extensions").performScrollTo().performClick()
        compose.onNodeWithText("Music from Echo").assertIsDisplayed()
        captureScreenshot("echo", screenshotDirectory)
        compose.onNodeWithText("Radio").performClick()
        compose.onNodeWithText("Add station").assertIsDisplayed()
        captureScreenshot("radio", screenshotDirectory)

        check(screenshotDirectory.listFiles()?.count { it.extension == "png" } == 9) {
            "Expected nine UI screenshots in ${screenshotDirectory.absolutePath}"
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
