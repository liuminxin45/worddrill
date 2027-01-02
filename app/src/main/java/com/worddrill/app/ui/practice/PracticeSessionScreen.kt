package com.worddrill.app.ui.practice

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.worddrill.app.ui.theme.WordDrillThemeTokens

/** Measure the actual glyphs at the current font scale before the first draw. */
@Composable
internal fun FitWord(text: String, modifier: Modifier = Modifier, maxSp: Int = 42) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.headlineMedium.copy(
        color = WordDrillThemeTokens.palette.textPrimary,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
        textAlign = TextAlign.Center,
    )
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = constraints.maxWidth
        val (size, scroll) = remember(text, maxSp, width, density, measurer, style) {
            fun fits(n: Int): Boolean = measurer.measure(
                text = AnnotatedString(text),
                style = style.copy(fontSize = n.sp, lineHeight = (n + 10).sp),
                softWrap = false, maxLines = 1,
            ).let { it.size.width <= width - maxOf(6, width / 30) && !it.didOverflowWidth }
            var low = minOf(14, maxSp)
            var high = maxSp
            while (low < high) {
                val middle = (low + high + 1) / 2
                if (fits(middle)) low = middle else high = middle - 1
            }
            low to !fits(low)
        }
        key(text) {
            BasicText(
                text = text, maxLines = 1, softWrap = false,
                style = style.copy(fontSize = size.sp, lineHeight = (size + 10).sp),
                modifier = if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun PracticeSessionScreen(vm: PracticeSessionViewModel, onBack: () -> Unit, paused: Boolean) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val p = WordDrillThemeTokens.palette
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val item = state.currentItem
    val focused = LocalWindowInfo.current.isWindowFocused
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle, vm) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> { resumed = false; vm.pauseQuestion() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            vm.pauseQuestion()
        }
    }
    val active = resumed && !paused && focused
    if (active && state.waiting) {
        val index = state.currentIndex
        LaunchedEffect(vm, index) {
            kotlinx.coroutines.delay(2_000)
            vm.finishBreak(index)
        }
    }
    if (active && item != null) {
        QuietPractice(vm::stopSpeech)
        // Flipping, replaying and recomposing the same card must not refill the timer.
        DisposableEffect(vm, state.currentIndex, item) {
            if (!state.answered) {
                vm.resumeQuestion(item)
                if (!vm.uiState.value.answered) vm.speakCurrent()
            }
            onDispose { vm.pauseQuestion() }
        }
    }
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.writeFailed) Text("有学习记录未能保存", color = p.wrong, fontSize = 13.sp)
        when {
            state.finished -> ResultScreen(state.records, state.unresolved, vm::retryWrong, onBack)
            state.error != null -> {
                Spacer(Modifier.weight(1f))
                Text(state.error.orEmpty(), color = p.textPrimary)
                Button(onClick = onBack, modifier = Modifier.padding(20.dp)) { Text("返回") }
                Spacer(Modifier.weight(1f))
            }
            state.waiting -> {
                Spacer(Modifier.weight(1f))
                Text("再想一想", color = p.textSecondary)
                Spacer(Modifier.weight(1f))
            }
            item == null -> {
                TextButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) { Text("返回") }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            else -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack, contentPadding = PaddingValues(4.dp)) { Text("退出") }
                    Text(if (state.repeating) "错题回练" else if (item.flashcard) "闪卡快刷" else "英译汉", modifier = Modifier.weight(1f),
                        color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    if (item.flashcard) TextButton(enabled = state.canUndo && !state.answered, onClick = vm::undoCard, contentPadding = PaddingValues(4.dp)) { Text("撤销") }
                    Text("${state.position} / ${state.totalPlanned}", color = p.brand, fontSize = 14.sp)
                }
                LinearProgressIndicator(
                    progress = { state.position.toFloat() / state.totalPlanned.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                if (item.flashcard) FlashcardDeck(state, vm, active) else QuickQuestion(state, vm, active)
            }
        }
    }
}
