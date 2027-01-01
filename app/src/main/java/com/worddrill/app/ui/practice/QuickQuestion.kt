package com.worddrill.app.ui.practice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import kotlinx.coroutines.delay

@Composable
internal fun QuickQuestion(state: PracticeSessionUiState, vm: PracticeSessionViewModel, active: Boolean) {
    val item = state.currentItem ?: return
    val p = WordDrillThemeTokens.palette
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val index = state.currentIndex
    LaunchedEffect(index, active, state.answered) {
        if (active && state.answered && state.lastCorrect) {
            delay(150)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vm.advanceAnswered(index)
        }
    }
    val wrong = state.answered && !state.lastCorrect
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        val landscape = maxWidth > 445.dp && maxHeight < 435.dp
        val compact = height < 580.dp
        val diameter = if (landscape) minOf(maxWidth * .42f, (height - 12.dp).coerceAtLeast(160.dp))
            else minOf(maxWidth, 300.dp, (height - if (compact) 295.dp else 354.dp).coerceAtLeast(164.dp))
        val ring: @Composable () -> Unit = {
            WordCircle(item.word.text, diameter, vm.clock, active, state.answered, state.timedOut, vm::speakCurrent)
            state.voiceHint?.let {
                Text(it, fontSize = 13.sp, color = p.textSecondary, textAlign = TextAlign.Center)
            }
        }
        val answers: @Composable () -> Unit = {
            key(index) {
                item.options.forEachIndexed { choice, meaning ->
                    val correct = state.answered && choice == item.correctOption
                    val missed = wrong && choice == state.selectedOption
                    val ink = when {
                        correct -> p.correct
                        missed -> p.wrong
                        else -> p.textPrimary
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(vertical = if (compact) 3.dp else 4.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = when {
                            correct -> p.correctBg
                            missed -> p.wrongBg
                            else -> p.surface
                        },
                        border = if (correct || missed) BorderStroke(1.dp, ink) else null,
                    ) {
                        Row(
                            Modifier.clickable(enabled = active && !state.answered) { vm.chooseQuick(index, choice) }
                                .heightIn(min = if (compact) 48.dp else 56.dp)
                                .padding(horizontal = 16.dp, vertical = if (compact) 4.dp else 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(when {
                                correct -> "✓"
                                missed -> "×"
                                else -> ('A' + choice).toString()
                            }, Modifier.width(30.dp), color = if (correct || missed) ink else p.textSecondary,
                                fontWeight = FontWeight.Bold)
                            Text(meaning, color = ink, fontSize = 17.sp, lineHeight = 23.sp)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().heightIn(min = if (compact) 54.dp else 62.dp), contentAlignment = Alignment.Center) {
                if (wrong) {
                    Button(onClick = { vm.advanceAnswered(index) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = active, shape = RoundedCornerShape(16.dp)) { Text("下一题") }
                } else if (state.answered) {
                    Text("正确", color = p.correct, fontSize = 15.sp)
                } else {
                    TextButton(
                        onClick = { vm.chooseQuick(index, -1) }, enabled = active,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("不认识", color = p.textSecondary) }
                }
            }
        }
        if (landscape) {
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(diameter).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally) { ring() }
                Column(Modifier.weight(1f).verticalScroll(key(index) { rememberScrollState() })) { answers() }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().verticalScroll(key(index) { rememberScrollState() })
                    .heightIn(min = height).padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                ring()
                Spacer(Modifier.weight(1f).heightIn(min = 10.dp))
                answers()
            }
        }
    }
}
