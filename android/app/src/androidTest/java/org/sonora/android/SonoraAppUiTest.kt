package org.sonora.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SonoraAppUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun bottomNavigationOpensSettingsAndSessions() {
        compose.setContent {
            SonoraApp(controller = null, hasPermission = false)
        }

        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("PLAYBACK & AUDIO").assertIsDisplayed()
        compose.onNodeWithText("Sleep timer").assertIsDisplayed()
        compose.onNodeWithText("UNAVAILABLE").assertIsDisplayed()

        compose.onNodeWithText("Sessions").performClick()
        compose.onNodeWithText("Listen in sync").assertIsDisplayed()
        compose.onNodeWithText("Session hosting").assertIsDisplayed()
        compose.onNodeWithText("Requires a session service").assertIsDisplayed()
    }

    @Test
    fun permissionDeniedEmptyLibraryDoesNotPretendToHaveTracks() {
        compose.setContent {
            SonoraApp(controller = null, hasPermission = false)
        }

        compose.onNodeWithText("Grant audio access to scan this device").assertIsDisplayed()
        compose.onNodeWithText("Permission needed").assertIsDisplayed()
    }

    @Test
    fun searchAndLibraryShowTheirEmptyStates() {
        compose.setContent {
            SonoraApp(controller = null, hasPermission = false)
        }

        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Find something").assertIsDisplayed()
        compose.onNodeWithText("Search your library").assertIsDisplayed()
        compose.onNodeWithText("Songs, artists, albums").performTextInput("no matching track")
        compose.onNodeWithText("No matches").assertIsDisplayed()

        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Your collection").assertIsDisplayed()
        compose.onNodeWithText("Music access needed").assertIsDisplayed()
    }
}
