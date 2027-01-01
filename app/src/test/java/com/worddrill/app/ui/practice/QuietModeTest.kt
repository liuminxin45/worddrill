package com.worddrill.app.ui.practice

import android.app.Application
import android.app.NotificationManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.worddrill.app.ui.theme.WordDrillTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuietModeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onlyOffOrUnknownNeedsPrompt() {
        assertTrue(shouldOfferQuietMode(NotificationManager.INTERRUPTION_FILTER_ALL))
        assertTrue(shouldOfferQuietMode(NotificationManager.INTERRUPTION_FILTER_UNKNOWN))
        assertFalse(shouldOfferQuietMode(NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertFalse(shouldOfferQuietMode(NotificationManager.INTERRUPTION_FILTER_ALARMS))
        assertFalse(shouldOfferQuietMode(NotificationManager.INTERRUPTION_FILTER_NONE))
    }

    @Test fun canStartWithoutChangingSystemSettings() {
        var opened = false
        var started = false
        compose.setContent {
            WordDrillTheme {
                QuietModePrompt(onEnable = { opened = true }, onStart = { started = true }, onDismiss = {})
            }
        }
        compose.onNodeWithText("开启勿扰？").assertIsDisplayed()
        compose.onNodeWithText("直接开始").performClick()
        compose.runOnIdle {
            assertTrue(started)
            assertFalse(opened)
        }
    }

    @Test fun requestingSettingsDoesNotAlsoStart() {
        var opened = false
        var started = false
        compose.setContent {
            WordDrillTheme {
                QuietModePrompt(onEnable = { opened = true }, onStart = { started = true }, onDismiss = {})
            }
        }
        compose.onNodeWithText("去开启").performClick()
        compose.runOnIdle {
            assertTrue(opened)
            assertFalse(started)
        }
    }
}
