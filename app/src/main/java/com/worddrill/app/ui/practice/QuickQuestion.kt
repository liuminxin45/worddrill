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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.worddrill.app.R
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
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vm.advanceQuick(index)
        }
    }
    val wrong = state.answered && !state.lastCorrect
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(
            Modifier.fillMaxWidth().verticalScroll(key(index) { rememberScrollState() })
                .heightIn(min = height).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Column(
                Modifier.fillMaxWidth().clickable(onClickLabel = "重听英文", onClick = vm::speakCurrent)
                    .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FitWord(item.word.text)
                Icon(painterResource(R.drawable.ic_volume_up), "重听", tint = p.brand)
            }
            state.voiceHint?.let {
                Text(it, fontSize = 13.sp, color = p.textSecondary, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.weight(1f))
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
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = when {
                            correct -> p.correctBg
                            missed -> p.wrongBg
                            else -> p.surface
                        },
                        border = if (correct || missed) BorderStroke(1.dp, ink) else null,
                    ) {
                        Row(
                            Modifier.clickable(enabled = !state.answered) { vm.chooseQuick(index, choice) }
                                .heightIn(min = 58.dp).padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(when {
                                correct -> "✓"
                                missed -> "×"
                                else -> ('A' + choice).toString()
                            }, Modifier.width(32.dp), color = if (correct || missed) ink else p.textSecondary,
                                fontWeight = FontWeight.Bold)
                            Text(meaning, color = ink, fontSize = 17.sp, lineHeight = 24.sp)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 62.dp), contentAlignment = Alignment.Center) {
                if (wrong) {
                    Button(onClick = { vm.advanceQuick(index) }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        shape = RoundedCornerShape(16.dp)) { Text("下一题") }
                } else if (state.answered) {
                    Text("正确", color = p.correct, fontSize = 15.sp)
                } else {
                    TextButton(
                        onClick = { vm.chooseQuick(index, -1) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    ) { Text("不认识", color = p.textSecondary) }
                }
            }
        }
    }
}
