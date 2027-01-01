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
internal fun PracticeSessionScreen(vm: PracticeSessionViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val p = WordDrillThemeTokens.palette
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var active by remember(lifecycle) { mutableStateOf(false) }
    DisposableEffect(lifecycle, vm) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> active = true
                Lifecycle.Event.ON_PAUSE -> { active = false; vm.stopSpeech() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            vm.stopSpeech()
        }
    }
    val item = state.currentItem
    LaunchedEffect(active, state.currentIndex, item?.word?.id) {
        if (active && item != null && !state.answered) vm.speakCurrent()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.writeFailed) Text("有学习记录未能保存", color = p.wrong, fontSize = 13.sp)
        when {
            state.finished -> ResultScreen(state.records, vm::retryWrong, onBack)
            state.error != null -> {
                Spacer(Modifier.weight(1f))
                Text(state.error.orEmpty(), color = p.textPrimary)
                Button(onClick = onBack, modifier = Modifier.padding(20.dp)) { Text("返回") }
                Spacer(Modifier.weight(1f))
            }
            item == null -> {
                TextButton(onClick = onBack, modifier = Modifier.align(Alignment.Start)) { Text("返回") }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            else -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text("退出") }
                    Text(if (item.flashcard) "闪卡快刷" else "英译汉", modifier = Modifier.weight(1f),
                        color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                    if (item.flashcard) TextButton(enabled = state.currentIndex > 0, onClick = vm::undoCard) { Text("撤销") }
                    Text("${state.currentIndex + 1} / ${state.totalPlanned}", color = p.brand, fontSize = 14.sp)
                }
                LinearProgressIndicator(
                    progress = { (state.currentIndex + 1f) / state.totalPlanned.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                if (item.flashcard) FlashcardDeck(state, vm) else QuickQuestion(state, vm, active)
            }
        }
    }
}
