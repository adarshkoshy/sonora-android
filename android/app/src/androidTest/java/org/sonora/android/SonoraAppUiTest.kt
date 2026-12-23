package org.sonora.android

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        compose.onNodeWithText("PLAYBACK & AUDIO").assertExists()
        compose.onNodeWithText("Sleep timer").assertExists()
        compose.onNodeWithText("UNAVAILABLE").assertExists()

        compose.onNodeWithText("Sessions").performClick()
        compose.onNodeWithText("Listen in sync").assertExists()
        compose.onNodeWithText("Session hosting").assertExists()
        compose.onNodeWithText("Requires a session service").assertExists()
    }

    @Test
    fun permissionDeniedEmptyLibraryDoesNotPretendToHaveTracks() {
        compose.setContent {
            SonoraApp(controller = null, hasPermission = false)
        }

        compose.onNodeWithText("Grant audio access to scan this device").assertExists()
        compose.onNodeWithText("Permission needed").assertExists()
    }
}
