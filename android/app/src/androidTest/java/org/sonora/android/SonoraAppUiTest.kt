package org.sonora.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import java.io.File
import java.io.FileOutputStream
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SonoraAppUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun libraryAndRepoThemeAlwaysUsesSonoraDarkCanvas() {
        compose.setContent {
            IndexTheme {
                Box(
                    Modifier.fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .testTag("index-theme-background")
                )
            }
        }
        val pixel = compose.onNodeWithTag("index-theme-background")
            .captureToImage().toPixelMap()[0, 0]
        check(pixel.toArgb() == Color(0xFF101113).toArgb()) {
            "Library and Extension Repo must use Sonora's #101113 canvas, got $pixel"
        }
    }

    @Test
    fun mornyeLyricsExtensionsAndResultsAreVisible() {
        compose.setContent {
            SonoraTheme {
                SonoraMornyeDownloadsScreen(
                    onBack = {},
                    hasMiniPlayer = false,
                    catalogStateForTest = org.sonora.android.mornye.MornyeProviderCatalogState(
                        lyricsExtensions = listOf(
                            org.sonora.android.mornye.MornyeLyricsExtension(
                                id = "apple-music",
                                displayName = "Apple Music",
                            ),
                        ),
                        lyricsResult = org.sonora.android.mornye.MornyeLyricsResult(
                            extensionId = "apple-music",
                            source = "Apple Music",
                            syncType = "LINE_SYNCED",
                            instrumental = false,
                            lyrics = "[00:01.00]Fixture lyric line",
                        ),
                    ),
                    downloadsForTest = emptyList(),
                    onEnqueueForTest = {},
                    onCancelForTest = {},
                    onClearFinishedForTest = {},
                )
            }
        }
        compose.onNodeWithText("LYRICS FROM INSTALLED EXTENSIONS").assertIsDisplayed()
        compose.onNodeWithText("Apple Music").assertIsDisplayed()
        compose.onNodeWithText("apple-music").assertIsDisplayed()
        compose.onNodeWithText("Fixture lyric line", substring = true).assertIsDisplayed()
    }

    @Test
    fun mornyeMetadataSearchResultCanPopulateDownloadQueueForm() {
        compose.setContent {
            SonoraTheme {
                SonoraMornyeDownloadsScreen(
                    onBack = {},
                    hasMiniPlayer = false,
                    catalogStateForTest = org.sonora.android.mornye.MornyeProviderCatalogState(
                        metadataResults = listOf(
                            org.sonora.android.mornye.MornyeMetadataSearchResult(
                                id = "online-track-42",
                                name = "Online Fixture Song",
                                artists = "Fixture Artist",
                                albumName = "Fixture Album",
                                coverUrl = "",
                                durationMs = 180_000,
                                providerId = "fixture-metadata",
                            ),
                        ),
                    ),
                    downloadsForTest = emptyList(),
                    onEnqueueForTest = {},
                    onCancelForTest = {},
                    onClearFinishedForTest = {},
                )
            }
        }
        compose.onAllNodesWithText("Online Fixture Song").get(0).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Fixture Artist · Fixture Album").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Use ID").performScrollTo().performClick()
        compose.onNodeWithText("online-track-42").performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("Online Fixture Song").get(1).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun mornyeSearchResultHandoffPrefillsExistingDownloadRequest() {
        val result = org.sonora.android.mornye.MornyeMetadataSearchResult(
            id = "prefill-track-id",
            name = "Prefilled Song",
            artists = "Prefilled Artist",
            albumName = "Prefilled Album",
            coverUrl = "",
            durationMs = 180_000L,
            providerId = "fixture-provider",
        )
        val requests = mutableListOf<org.sonora.android.mornye.MornyeDownloadCommands.Request>()
        val providers = listOf(
            org.sonora.android.mornye.MornyeDownloadProvider(
                id = "fixture-provider",
                name = "Fixture Provider",
                priority = 0,
                qualityOptions = listOf(
                    org.sonora.android.mornye.MornyeQualityChoice("fixture-quality", "Lossless", "flac", "Fixture quality"),
                ),
            ),
        )
        compose.setContent {
            SonoraTheme {
                SonoraMornyeDownloadsScreen(
                    onBack = {},
                    hasMiniPlayer = false,
                    initialResult = result,
                    catalogStateForTest = org.sonora.android.mornye.MornyeProviderCatalogState(providers = providers),
                    downloadsForTest = emptyList(),
                    onEnqueueForTest = requests::add,
                    onCancelForTest = {},
                    onClearFinishedForTest = {},
                )
            }
        }
        compose.onNodeWithText("Source track ID").performScrollTo()
        compose.onNodeWithText("prefill-track-id").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Prefilled Song").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("mornye-lyrics-artist").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Prefilled Album").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Duration: 3:00", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("mornye-start-download").performScrollTo().assertIsEnabled().performClick()
        val request = requests.single()
        check(request.trackId == "prefill-track-id")
        check(request.title == "Prefilled Song")
        check(request.artist == "Prefilled Artist")
        check(request.album == "Prefilled Album")
        check(request.providerId == "fixture-provider")
        check(request.qualityId == "fixture-quality")
    }

    @Test
    fun mornyePopulatedProvidersSelectQualityAndBuildExpectedQueueRequest() {
        val providers = listOf(
            org.sonora.android.mornye.MornyeDownloadProvider(
                id = "provider-a",
                name = "Provider A",
                priority = 0,
                qualityOptions = listOf(
                    org.sonora.android.mornye.MornyeQualityChoice("lossless", "Lossless", "flac", "Original quality"),
                ),
            ),
            org.sonora.android.mornye.MornyeDownloadProvider(
                id = "provider-b",
                name = "Provider B",
                priority = 1,
                qualityOptions = listOf(
                    org.sonora.android.mornye.MornyeQualityChoice("mp3-320", "MP3 320", "mp3", "High quality"),
                    org.sonora.android.mornye.MornyeQualityChoice("mp3-128", "MP3 128", "mp3", "Smaller file"),
                ),
            ),
        )
        val queue = listOf(
            org.sonora.android.mornye.MornyeDownloadState(
                id = "fixture-download",
                trackId = "fixture-track",
                title = "Fixture Track",
                status = org.sonora.android.mornye.MornyeDownloadStatus.DOWNLOADING,
                progress = 42,
                message = "Downloading from Provider A",
                providerName = "Provider A",
                qualityLabel = "Lossless",
            ),
        )
        val requests = mutableListOf<org.sonora.android.mornye.MornyeDownloadCommands.Request>()
        val cancelledIds = mutableListOf<String>()
        var clearFinishedCalled = false
        compose.setContent {
            SonoraTheme {
                SonoraMornyeDownloadsScreen(
                    onBack = {},
                    hasMiniPlayer = true,
                    catalogStateForTest = org.sonora.android.mornye.MornyeProviderCatalogState(providers = providers),
                    downloadsForTest = queue,
                    onEnqueueForTest = requests::add,
                    onCancelForTest = cancelledIds::add,
                    onClearFinishedForTest = { clearFinishedCalled = true },
                )
            }
        }

        compose.onNodeWithTag("mornye-provider-selector").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Lossless").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("MP3 320").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Downloading from Provider A").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Cancel Fixture Track").performScrollTo().performClick()
        check(cancelledIds == listOf("fixture-download")) { "Unexpected cancellation request: $cancelledIds" }
        compose.onNodeWithText("Clear finished").performScrollTo().performClick()
        check(clearFinishedCalled) { "Clear finished action was not forwarded" }

        compose.onNodeWithText("Source track ID").performScrollTo()
        compose.onNodeWithTag("mornye-start-download").performScrollTo().assertIsNotEnabled()
        check(requests.isEmpty()) { "A blank source track ID must not enqueue a download" }
        compose.onNodeWithText("Paste the track ID from the source extension")
            .performTextInput("track-123")
        compose.onNodeWithTag("mornye-start-download").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Display title").performTextInput("Fixture Song")
        compose.onNodeWithTag("mornye-provider-selector").performScrollTo().performClick()
        compose.onNodeWithTag("mornye-provider-provider-b").performClick()
        compose.onNodeWithTag("mornye-quality-selector").performScrollTo().performClick()
        compose.onNodeWithTag("mornye-quality-mp3-320").performClick()
        compose.onNodeWithTag("mornye-start-download").performScrollTo().performClick()

        check(requests.size == 1) { "Expected exactly one queue request, got ${requests.size}" }
        val request = requests.single()
        check(request.trackId == "track-123")
        check(request.title == "Fixture Song")
        check(request.providerId == "provider-b")
        check(request.qualityId == "mp3-320")
        check(request.priorityOrder == listOf("provider-b", "provider-a"))
    }

    @Test
    fun mornyeQueueRendersQueuedAndTerminalStatesWithoutOfferingCancellation() {
        val queue = listOf(
            org.sonora.android.mornye.MornyeDownloadState(
                id = "queued-id", trackId = "queued-track", title = "Queued Fixture",
                status = org.sonora.android.mornye.MornyeDownloadStatus.QUEUED,
                message = "Waiting in queue", progress = 0,
            ),
            org.sonora.android.mornye.MornyeDownloadState(
                id = "complete-id", trackId = "complete-track", title = "Completed Fixture",
                status = org.sonora.android.mornye.MornyeDownloadStatus.COMPLETED,
                message = "Saved to library", progress = 100,
            ),
            org.sonora.android.mornye.MornyeDownloadState(
                id = "failed-id", trackId = "failed-track", title = "Failed Fixture",
                status = org.sonora.android.mornye.MornyeDownloadStatus.FAILED,
                message = "Provider returned no matching track",
            ),
            org.sonora.android.mornye.MornyeDownloadState(
                id = "cancelled-id", trackId = "cancelled-track", title = "Cancelled Fixture",
                status = org.sonora.android.mornye.MornyeDownloadStatus.CANCELLED,
                message = "Download cancelled",
            ),
        )
        val cancelled = mutableListOf<String>()
        var clearFinishedCalled = false
        compose.setContent {
            SonoraTheme {
                SonoraMornyeDownloadsScreen(
                    onBack = {},
                    hasMiniPlayer = false,
                    catalogStateForTest = org.sonora.android.mornye.MornyeProviderCatalogState(),
                    downloadsForTest = queue,
                    onEnqueueForTest = {},
                    onCancelForTest = cancelled::add,
                    onClearFinishedForTest = { clearFinishedCalled = true },
                )
            }
        }
        compose.onNodeWithText("Queued Fixture").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("QUEUED").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Completed Fixture").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("COMPLETED").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Failed Fixture").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("FAILED").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cancelled Fixture").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("CANCELLED").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Clear finished").performScrollTo().performClick()
        check(clearFinishedCalled) { "Terminal queue cleanup was not forwarded" }
        compose.onAllNodesWithContentDescription("Cancel Completed Fixture").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Cancel Failed Fixture").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Cancel Cancelled Fixture").assertCountEquals(0)
        check(cancelled.isEmpty()) { "Terminal entries must not offer cancellation: $cancelled" }
    }

    @Test
    fun mornyeQueueControlsDisableWhenProviderOrQualityIsUnavailable() {
        val hasProvider = mutableStateOf(false)
        compose.setContent {
            SonoraTheme {
                SonoraMornyeDownloadsScreen(
                    onBack = {},
                    hasMiniPlayer = false,
                    catalogStateForTest = org.sonora.android.mornye.MornyeProviderCatalogState(
                        providers = if (hasProvider.value) listOf(
                            org.sonora.android.mornye.MornyeDownloadProvider(
                                id = "provider-without-quality",
                                name = "Provider Without Quality",
                                priority = 0,
                                qualityOptions = emptyList(),
                            ),
                        ) else emptyList(),
                    ),
                    downloadsForTest = emptyList(),
                    onEnqueueForTest = {},
                    onCancelForTest = {},
                    onClearFinishedForTest = {},
                )
            }
        }
        compose.onNodeWithTag("mornye-provider-selector").assertIsNotEnabled()
        compose.onNodeWithTag("mornye-quality-selector").assertIsNotEnabled()
        compose.onNodeWithTag("mornye-start-download").assertIsNotEnabled()

        hasProvider.value = true
        compose.waitForIdle()
        compose.onNodeWithTag("mornye-provider-selector").performScrollTo().assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("mornye-quality-selector").assertIsNotEnabled()
        compose.onNodeWithTag("mornye-start-download").assertIsNotEnabled()
    }

    @Test
    fun repoAndEchoSwitcher() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val installedLabels = org.sonora.android.echo.EchoPackage.entries
            .filter { it.file(context).isFile }.map { it.label } +
            org.sonora.android.echo.EchoDynamicPackages.installed(context).map { it.label }
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        enableOnlineMode()
        compose.onNodeWithContentDescription("Switch Echo extension").performClick()
        if (installedLabels.isEmpty()) {
            compose.onNodeWithText("No Echo extensions are installed. Add one from Extension Repo.")
                .assertIsDisplayed()
        } else {
            installedLabels.forEach { label -> compose.onNodeWithText(label).assertIsDisplayed() }
        }
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Repo").performClick()
        compose.onNodeWithText("Mornye registry").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Echo catalog").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Repository URL").performTextInput("http://invalid")
        compose.onNodeWithText("Add Repository").performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Couldn’t load repository", substring = true).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText("Open Echo").performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithText("Music from Echo").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText("Music from Echo").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back from Echo").performClick()
        compose.onNodeWithText("Downloads").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("mornye-queue-download-heading").assertExists()
    }

    @Test
    fun switchBetweenInstalledEchoSources() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packages = org.sonora.android.echo.EchoPackage.entries
        org.junit.Assume.assumeTrue(packages.all { it.file(context).isFile })
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        enableOnlineMode()
        for (pkg in packages) {
            compose.onNodeWithContentDescription("Switch Echo extension").performClick()
            compose.onNodeWithText(pkg.label).performClick()
            compose.waitUntil(10000) {
                compose.onAllNodesWithText("Search").fetchSemanticsNodes().size == 2
            }
            compose.onNodeWithText(pkg.label).assertIsDisplayed()
            compose.onNodeWithText("Repo").performClick()
        }
    }

    @Test
    fun repositoryParsesMornyeAndPinnedEcho() {
        val url = org.sonora.android.echo.EchoPackage.TUNE.url
        val entries = readIndex("https://example.com/index.json",
            """{"extensions":[{"name":"Test","downloadUrl":"test.mornye-ext"},
                {"download_url":"$url"},{"url":"unverified.eapk"},{"url":"http://example.com/file"}]}""")
        check(entries.size == 2)
        check(entries.first().url == "https://example.com/test.mornye-ext")
        check(entries.last().echo == org.sonora.android.echo.EchoPackage.TUNE)
    }

    @Test
    fun bottomNavigationOpensSettingsAndSessions() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Repo").performClick()
        compose.onNodeWithText("Settings").performScrollTo().performClick()
        compose.onNodeWithText("Playback").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Podcasts and audiobooks").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("About").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Playback").performScrollTo().performClick()
        compose.onNodeWithText("Playback speed").assertIsDisplayed()
        compose.onAllNodesWithText("1.00x").assertCountEquals(2)
        compose.onNodeWithText("1.50x").performClick()
        compose.onAllNodesWithText("1.50x").assertCountEquals(2)
        compose.onNodeWithContentDescription("Back to settings").performClick()
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        compose.onNodeWithText("Theme accent").assertIsDisplayed()
        compose.onNodeWithText("Neutral accent").performClick()
        compose.onNodeWithContentDescription("Back to settings").performClick()
    }

    @Test
    fun echoCanReturnToSettingsWithoutAHost() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        enableOnlineMode()
        compose.onNodeWithText("Repo").performClick()
        compose.onNodeWithText("Settings").performScrollTo().performClick()
        compose.onNodeWithTag("settings-row-extensions").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("destination-state-echo").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("destination-echo").assertIsDisplayed()
        compose.onNodeWithText("Music from Echo").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back from Echo").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Settings").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("settings-screen-title").assertIsDisplayed()
    }

    @Test
    fun settingsOpensMornyeProviderAndDownloadControls() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Repo").performClick()
        compose.onNodeWithText("Settings").performScrollTo().performClick()
        compose.onNodeWithTag("settings-row-download").performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag("destination-state-downloads").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("destination-downloads").assertIsDisplayed()
        compose.onNodeWithText("Mornye downloads").assertIsDisplayed()
        compose.onNodeWithText("QUEUE A DOWNLOAD").assertExists()
        compose.onNodeWithTag("mornye-download-queue-heading").assertExists()
        compose.onNodeWithText("Source track ID").performScrollTo().assertExists()
        compose.onNodeWithText("Import extension package").performScrollTo().assertExists()
        // The emulator has no installed Mornye provider package. Keep this UI test
        // hermetic: verify the live screen's controls without waiting on native
        // provider discovery, which depends on runtime initialization.
        compose.onNodeWithContentDescription("Back to settings").performClick()
        // The Settings page header is the stable navigation landmark; the section title
        // is farther down the scrollable content and should be queried after restoration.
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Settings").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("settings-screen-title").assertIsDisplayed()
        compose.onNodeWithText("PLAYBACK & AUDIO").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun homeFeedAndEditHomePreferences() {
        // Remove only the fixture left by an earlier instrumentation run.
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("sonora_library", Context.MODE_PRIVATE)
        val names = prefs.getStringSet("playlist_names", emptySet()).orEmpty()
        prefs.edit().putStringSet("playlist_names", names - "Instrumentation UI Test").apply()
        compose.setContent { SonoraApp(controller = null, hasPermission = true, tracksForTest = emptyList()) }

        compose.onAllNodesWithText("Home", substring = false)[0].assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit Home").performClick()
        compose.onNodeWithText("Top Picks for You").assertIsDisplayed()
        compose.onNodeWithText("Recently Played").assertIsDisplayed()
        compose.onNodeWithText("Quick play").assertIsDisplayed()
        compose.onNodeWithText("Recently added").assertIsDisplayed()
        compose.onNodeWithText("Your stations").assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()

        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithContentDescription("Library options").performClick()
        compose.onNodeWithText("Favorites").performClick()
        compose.onNodeWithText("0 liked songs").assertIsDisplayed()

        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Library").performClick()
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
        compose.onNodeWithText("Songs").performClick()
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
        compose.onNodeWithText("Songs").performClick()
        compose.onNodeWithText("Music access needed").assertIsDisplayed()
        compose.onNodeWithText("Allow audio access to see your local library.").assertIsDisplayed()
    }

    @Test
    fun searchAndLibraryShowTheirEmptyStates() {
        compose.setContent { SonoraApp(controller = null, hasPermission = false) }
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("FIND SOMETHING").assertIsDisplayed()
        compose.onNodeWithText("Search songs, artists and albums stored on this device.").assertIsDisplayed()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("no matching track")
        compose.onNodeWithText("No local matches.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithText("Search songs, artists and albums stored on this device.").assertIsDisplayed()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Songs").performClick()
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
        val minimizeHandle = compose.onNodeWithContentDescription("Close now playing; swipe down to minimize")
        minimizeHandle.assertIsDisplayed()
        compose.onAllNodesWithText("Fixture Artist")[0].assertIsDisplayed()
        minimizeHandle.performTouchInput { swipeDown() }
        compose.onNodeWithContentDescription("Open now playing").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open now playing").performClick()
        compose.onNodeWithContentDescription("Close now playing; swipe down to minimize").assertIsDisplayed()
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
    fun swipingDownOnPlayerArtworkMinimizesToMiniPlayer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val song = demoTrack(context)
        compose.setContent {
            SonoraApp(controller = null, hasPermission = true, tracksForTest = listOf(song))
        }

        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("Sonora UI Fixture")
        compose.onAllNodesWithText("Sonora UI Fixture")[1].performClick()
        compose.onNodeWithContentDescription("Open now playing").performClick()
        compose.onNodeWithContentDescription("Now playing surface").assertIsDisplayed()
        compose.onNodeWithContentDescription("Now playing surface").performTouchInput {
            swipeDown(startY = height * .20f, endY = height * .78f)
        }

        compose.onNodeWithContentDescription("Open now playing").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Close now playing; swipe down to minimize").assertCountEquals(0)
    }

    @Test
    fun capturesLiquidGlassUiScreenshots() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val screenshotDirectory = File(context.filesDir, "ui-screenshots")
        screenshotDirectory.mkdirs()
        screenshotDirectory.listFiles()?.forEach(File::delete)

        val cover = File(context.cacheDir, "test-cover.png")
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val brush = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        brush.shader = android.graphics.LinearGradient(0f, 0f, 512f, 512f,
            0xff2f1660.toInt(), 0xffe55339.toInt(), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawPaint(brush)
        brush.shader = null
        brush.color = 0xffffc680.toInt()
        canvas.drawCircle(256f, 238f, 124f, brush)
        brush.color = 0xff311758.toInt()
        canvas.drawCircle(90f, 775f, 520f, brush)
        cover.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val song = demoTrack(context).copy(artworkUri = android.net.Uri.fromFile(cover))
        val screenshotProviders = listOf(
            org.sonora.android.mornye.MornyeDownloadProvider(
                id = "fixture-primary", name = "Fixture Primary", priority = 0,
                qualityOptions = listOf(
                    org.sonora.android.mornye.MornyeQualityChoice("fixture-lossless", "Lossless", "flac", "Original quality"),
                ),
            ),
            org.sonora.android.mornye.MornyeDownloadProvider(
                id = "fixture-secondary", name = "Fixture Secondary", priority = 1,
                qualityOptions = listOf(
                    org.sonora.android.mornye.MornyeQualityChoice("fixture-mp3", "MP3 320", "mp3", "High quality"),
                ),
            ),
        )
        val screenshotQueue = listOf(
            org.sonora.android.mornye.MornyeDownloadState(
                id = "screenshot-download", trackId = "fixture-track", title = "Fixture Download",
                status = org.sonora.android.mornye.MornyeDownloadStatus.DOWNLOADING,
                progress = 64, message = "Downloading fixture track",
                providerName = "Fixture Primary", qualityLabel = "Lossless",
            ),
        )
        val screenshotMode = mutableStateOf("app")
        compose.setContent {
            key(screenshotMode.value) {
                when (screenshotMode.value) {
                "app" -> SonoraApp(controller = null, hasPermission = true, tracksForTest = listOf(song))
                "mornye-populated-player" -> SonoraTheme {
                    Box(Modifier.fillMaxSize().sonoraBackdrop()) {
                    SonoraMornyeDownloadsScreen(
                        onBack = {}, hasMiniPlayer = true,
                        catalogStateForTest = org.sonora.android.mornye.MornyeProviderCatalogState(providers = screenshotProviders),
                        downloadsForTest = screenshotQueue,
                        onEnqueueForTest = {}, onCancelForTest = {}, onClearFinishedForTest = {},
                    )
                    }
                }
                "mornye-populated-no-player" -> SonoraTheme {
                    Box(Modifier.fillMaxSize().sonoraBackdrop()) {
                    SonoraMornyeDownloadsScreen(
                        onBack = {}, hasMiniPlayer = false,
                        catalogStateForTest = org.sonora.android.mornye.MornyeProviderCatalogState(providers = screenshotProviders),
                        downloadsForTest = screenshotQueue,
                        onEnqueueForTest = {}, onCancelForTest = {}, onClearFinishedForTest = {},
                    )
                    }
                }
                "mornye-empty-no-player" -> SonoraTheme {
                    Box(Modifier.fillMaxSize().sonoraBackdrop()) {
                    SonoraMornyeDownloadsScreen(
                        onBack = {}, hasMiniPlayer = false,
                        catalogStateForTest = org.sonora.android.mornye.MornyeProviderCatalogState(),
                        downloadsForTest = emptyList(),
                        onEnqueueForTest = {}, onCancelForTest = {}, onClearFinishedForTest = {},
                    )
                    }
                }
                }
            }
        }
        captureScreenshot("home", screenshotDirectory)
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Open audio").assertExists()
        captureScreenshot("library", screenshotDirectory)
        compose.onNodeWithText("Repo").performClick()
        compose.onNodeWithText("Add Repository").assertIsDisplayed()
        captureScreenshot("repo", screenshotDirectory)

        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("Sonora UI Fixture")
        compose.onAllNodesWithText("Sonora UI Fixture")[1].performClick()
        compose.onNodeWithContentDescription("Playback progress").assertIsDisplayed()
        captureScreenshot("mini-player", screenshotDirectory)
        compose.onNodeWithContentDescription("Open now playing").performClick()
        compose.onNodeWithContentDescription("Close now playing; swipe down to minimize").assertIsDisplayed()
        captureScreenshot("now-playing", screenshotDirectory)

        compose.onNodeWithContentDescription("Open queue").performClick()
        compose.onNodeWithText("Up next").assertIsDisplayed()
        captureScreenshot("queue", screenshotDirectory)
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Close now playing; swipe down to minimize").performClick()

        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Playlists").performClick()
        compose.onNodeWithContentDescription("Create playlist").performClick()
        compose.onNodeWithText("New playlist").assertIsDisplayed()
        captureScreenshot("playlist-dialog", screenshotDirectory)

        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Repo").performClick()
        compose.onNodeWithText("Settings").performScrollTo().performClick()
        compose.onNodeWithTag("settings-row-download").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithTag("destination-state-downloads").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("destination-downloads").assertIsDisplayed()
        compose.onNodeWithText("Mornye downloads").assertIsDisplayed()
        compose.onNodeWithTag("mornye-queue-download-heading").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Source track ID").performScrollTo().assertExists()
        compose.waitForIdle()
        captureScreenshot("mornye-live-with-player", screenshotDirectory)

        screenshotMode.value = "mornye-populated-player"
        compose.waitForIdle()
        // Keep the initial top-of-screen framing. Scrolling to controls before capture
        // produced different crops on API 29 and API 35.
        compose.onNodeWithTag("mornye-provider-selector").assertExists()
        compose.onNodeWithText("Downloading fixture track").assertExists()
        captureScreenshot("mornye-populated-with-player", screenshotDirectory)

        screenshotMode.value = "mornye-populated-no-player"
        compose.waitForIdle()
        compose.onNodeWithTag("mornye-provider-selector").assertExists()
        captureScreenshot("mornye-populated-no-player", screenshotDirectory)

        screenshotMode.value = "mornye-empty-no-player"
        compose.waitForIdle()
        compose.onNodeWithText("No active download providers").assertExists()
        captureScreenshot("mornye-empty-no-player", screenshotDirectory)

        screenshotMode.value = "app"
        compose.waitForIdle()

        enableOnlineMode()
        compose.onNodeWithText("Repo").performClick()
        compose.onNodeWithText("Settings").performScrollTo().performClick()
        compose.onNodeWithText("Extensions").performClick()
        compose.onNodeWithText("Music from Echo").assertIsDisplayed()
        captureScreenshot("echo", screenshotDirectory)
        compose.onNodeWithText("Radio").performClick()
        compose.onNodeWithText("Add station").assertIsDisplayed()
        captureScreenshot("radio", screenshotDirectory)

        check(screenshotDirectory.listFiles()?.count { it.extension == "png" } == 13) {
            "Expected thirteen UI screenshots in ${screenshotDirectory.absolutePath}"
        }
    }

    private fun enableOnlineMode() {
        compose.onNodeWithText("Repo").performClick()
        compose.onNodeWithText("Settings").performScrollTo().performClick()
        val localMode = compose.onAllNodesWithText("Local · Echo search and browsing hidden")
            .fetchSemanticsNodes().isNotEmpty()
        if (localMode) compose.onNodeWithText("Search source").performScrollTo().performClick()
        compose.onNodeWithText("Home").performClick()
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

    @Test
    fun parsesMornyeSignedSessionGrantCallback() {
        val callback = MornyeAuthCallbackParser.parse(
            Intent(Intent.ACTION_VIEW, Uri.parse("mornye://session-grant?grant=opaque-grant&state=one-time-state"))
        )
        check(callback is MornyeAuthCallback.SessionGrant)
        assertEquals("one-time-state", callback.state)
        assertEquals("opaque-grant", callback.grant)
    }

    @Test
    fun parsesMornyeOAuthCallback() {
        val callback = MornyeAuthCallbackParser.parse(
            Intent(Intent.ACTION_VIEW, Uri.parse("mornye://callback?code=oauth-code&state=oauth-state"))
        )
        check(callback is MornyeAuthCallback.OAuthCode)
        assertEquals("oauth-state", callback.state)
        assertEquals("oauth-code", callback.code)
    }

    @Test
    fun parsesMornyeSpotifyOAuthCompatibilityCallback() {
        val callback = MornyeAuthCallbackParser.parse(
            Intent(Intent.ACTION_VIEW, Uri.parse("mornye://spotify-callback?code=spotify-code&state=spotify-state"))
        )
        check(callback is MornyeAuthCallback.OAuthCode)
        assertEquals("spotify-state", callback.state)
        assertEquals("spotify-code", callback.code)
    }

    @Test
    fun rejectsMalformedOrAmbiguousMornyeCallbacks() {
        val invalid = listOf(
            "mornye://session-grant?grant=grant&state=nonce&cb_version=unsupported",
            "mornye://session-grant?grant=one&grant=two&state=nonce",
            "mornye://callback?code=code&state=one&state=two",
            "mornye://session-grant?grant=grant",
            "mornye://callback?code=code&state=nonce&extra=value",
            "https://session-grant?grant=grant&state=nonce",
            "mornye://session-grant@evil.test?grant=grant&state=nonce",
            "mornye://callback:8443?code=code&state=nonce",
            "mornye://callback/path?code=code&state=nonce",
            "mornye://callback?code=code&state=nonce#fragment",
            "mornye://unknown?code=code&state=nonce",
        )
        invalid.forEach { value ->
            assertNull(value, MornyeAuthCallbackParser.parse(
                Intent(Intent.ACTION_VIEW, Uri.parse(value))
            ))
        }
        assertNull(MornyeAuthCallbackParser.parse(Intent(Intent.ACTION_MAIN)))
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
