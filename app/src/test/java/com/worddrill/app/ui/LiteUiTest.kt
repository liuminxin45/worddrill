package com.worddrill.app.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.*
import com.worddrill.app.domain.scheduler.RecallPlan
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.worddrill.app.domain.model.Book
import com.worddrill.app.domain.model.PracticeMode
import com.worddrill.app.ui.practice.FitWord
import com.worddrill.app.ui.screens.PracticeScreen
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
class LiteUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun encouragementFitsOnOneLineAtLargeFontScale() {
        val word = "encouragement"
        compose.setContent {
            val screen = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(screen.density, 1.35f)) {
                WordDrillTheme {
                    Box(Modifier.width(232.dp)) { FitWord(word) }
                }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(word, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals(1, layout.lineCount)
        assertEquals(word.length, layout.getLineEnd(0))
        assertFalse("layout=${layout.size}, right=${layout.getLineRight(0)}, intrinsic=${layout.multiParagraph.maxIntrinsicWidth}, font=${layout.layoutInput.style.fontSize}, width=${layout.didOverflowWidth} height=${layout.didOverflowHeight}", layout.hasVisualOverflow)
        assertFalse(layout.isLineEllipsized(0))
    }

    @Test fun homeOpensOnlyTheTwoDrillModes() {
        val modes = mutableListOf<PracticeMode>()
        var settings = false
        val state = MainUiState(loading = false, selectedBook = Book(1L, "测试", true, 1200))
        compose.setContent {
            WordDrillTheme {
                PracticeScreen(state, 1000, {}, { settings = true }) { modes.add(it) }
            }
        }
        compose.onNodeWithText("导入 TXT").assertDoesNotExist()
        compose.onNodeWithText("更多练习方式").assertDoesNotExist()
        compose.onNodeWithText("闪卡快刷").performScrollTo().performClick()
        compose.onNodeWithText("英译汉").performScrollTo().performClick()
        compose.onNodeWithText("设置").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(PracticeMode.FLASHCARD, PracticeMode.EN_ZH), modes)
            assertTrue(settings)
        }
    }
    @Test fun homeWrongOnlyIsDistinctFromNormalCountsAndSupportsBothModes() {
        val modes = mutableListOf<Pair<PracticeMode, Int>>()
        val state = MainUiState(loading = false, selectedBook = Book(1L, "测试", true, 1200), wrongCount = 3)
        compose.setContent {
            var count by remember { mutableIntStateOf(100) }
            WordDrillTheme {
                PracticeScreen(state, count, {count = it}, {}) { modes.add(it to count) }
            }
        }
        compose.onNodeWithText("答错 3 词").assertExists()
        compose.onNodeWithText("错题专项").performScrollTo().performClick()
        compose.onNodeWithText("闪卡快刷").performScrollTo().performClick()
        compose.onNodeWithText("英译汉").performScrollTo().performClick()
        compose.onNodeWithText("1000").performScrollTo().performClick()
        compose.onNodeWithText("闪卡快刷").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(
                PracticeMode.FLASHCARD to RecallPlan.WRONG_ONLY,
                PracticeMode.EN_ZH to RecallPlan.WRONG_ONLY,
                PracticeMode.FLASHCARD to 1000,
            ), modes)
        }
    }

    @Test fun summarySettingsStayOneRowWhenEnabledOrDisabled() {
        compose.setContent {
            var enabled by remember { mutableStateOf(false) }
            WordDrillTheme {
                com.worddrill.app.daily.SummaryToggle(enabled, true) { enabled = it }
            }
        }
        val button = compose.onNodeWithContentDescription("每日学习汇总")
        val title = compose.onNodeWithText("每日学习汇总")
        button.assertIsOff()
        val location = title.fetchSemanticsNode().boundsInRoot
        button.performClick()
        button.assertIsOn()
        assertEquals(location, title.fetchSemanticsNode().boundsInRoot)
        for (text in listOf("设备代号", "立即同步", "仅上传汇总", "等待首份汇总", "已开启", "未开启")) {
            compose.onNodeWithText(text, substring = true).assertDoesNotExist()
        }
        button.performClick()
        button.assertIsOff()
    }
}
