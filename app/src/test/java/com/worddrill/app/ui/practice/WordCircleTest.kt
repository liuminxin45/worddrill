package com.worddrill.app.ui.practice

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
class WordCircleTest {
    @get:Rule val compose = createComposeRule()

    private fun label(word: String, timedOut: Boolean = false): TextLayoutResult {
        val clock = QuestionClock { 0L }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.35f)) {
                WordDrillTheme {
                    WordCircle(word, 200.dp, clock, active = false, answered = timedOut, timedOut = timedOut, onReplay = {})
                }
            }
        }
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(word, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    @Test fun oneWordFitsInsideSmallRingWithLargeFonts() {
        val word = "encouragement"
        val result = label(word)
        assertEquals(1, result.lineCount)
        assertEquals(word.length, result.getLineEnd(0))
        assertFalse(result.hasVisualOverflow)
        compose.onNodeWithText("10 秒").assertExists()
        compose.onNodeWithText("重听").assertExists()
    }

    @Test fun phraseFitsAndTimeoutIsExplicit() {
        val phrase = "take advantage of the chance"
        val result = label(phrase, timedOut = true)
        assertTrue(result.lineCount in 2..3)
        for (i in 1 until result.lineCount) assertEquals(' ', phrase[result.getLineStart(i) - 1])
        assertEquals(phrase.length, result.getLineEnd(result.lineCount - 1))
        assertFalse(result.hasVisualOverflow)
        compose.onNodeWithText("超时 · 不认识").assertExists()
    }
}
