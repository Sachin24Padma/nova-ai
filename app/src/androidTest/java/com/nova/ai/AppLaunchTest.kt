package com.nova.ai

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Launches the real app (real Hilt graph, Room DB, DataStore) and walks core navigation. */
@RunWith(AndroidJUnit4::class)
class AppLaunchTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun waitForText(text: String) =
        rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun homeLoadsAndSettingsAndPermissionsOpen() {
        waitForText("NOVA AI")
        rule.onNodeWithContentDescription("Settings").performClick()
        waitForText("AI models & API keys")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("See and manage everything NOVA can access"))
        rule.onAllNodesWithText("See and manage everything NOVA can access")[0].performClick()
        waitForText("Microphone")
    }
}
