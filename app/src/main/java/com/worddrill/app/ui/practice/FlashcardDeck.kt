package com.worddrill.app.ui.practice

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import kotlin.math.abs
import kotlinx.coroutines.delay

@Composable
internal fun FlashcardDeck(state: PracticeSessionUiState, vm: PracticeSessionViewModel, active: Boolean) {
    val item = state.currentItem ?: return
    val index = state.currentIndex
    // Let a front-side "forgot" show the answer without an extra tap.
    // Backgrounding or opening the exit dialog suspends automatic advancement.
    LaunchedEffect(index, active, state.answered) {
        if (active && state.answered && !state.timedOut) {
            delay(1_500)
            vm.advanceAnswered(index)
        }
    }
    val word = item.word
    val p = WordDrillThemeTokens.palette
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        key(index, word.id) {
            var drag by remember { mutableFloatStateOf(0f) }
            val x by animateFloatAsState(drag, tween(if (drag == 0f) 100 else 0), label = "swipe")
            val stroke = when {
                drag >= threshold -> p.correct
                drag <= -threshold -> p.wrong
                else -> p.divider
            }
            val canAnswer = active && !state.answered
            Surface(
                shape = RoundedCornerShape(26.dp), color = p.surface, border = BorderStroke(1.dp, stroke),
                modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                    translationX = x
                    rotationZ = (x / threshold * 3f).coerceIn(-8f, 8f)
                }.pointerInput(index, word.id, threshold, canAnswer) {
                    drag = 0f
                    if (canAnswer) detectHorizontalDragGestures(
                        onHorizontalDrag = { _, amount -> drag += amount },
                        onDragCancel = { drag = 0f },
                        onDragEnd = {
                            if (abs(drag) >= threshold) vm.rateCard(index, drag > 0f)
                            drag = 0f
                        },
                    )
                }.clickable(enabled = canAnswer, onClickLabel = "翻面", onClick = vm::flipFlashcard),
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
                    val height = maxHeight
                    val landscape = maxWidth > 435.dp && maxHeight < 360.dp
                    val diameter = if (landscape) minOf(maxWidth * .49f, maxHeight.coerceAtLeast(155.dp))
                        else minOf(maxWidth, 324.dp, (height - 178.dp).coerceAtLeast(176.dp))
                    val ring: @Composable () -> Unit = {
                        WordCircle(word.text, diameter, vm.clock, active, state.answered, state.timedOut, vm::speakCurrent)
                    }
                    val details: @Composable () -> Unit = {
                        val ipa = word.phoneticUs.ifBlank { word.phoneticUk }
                        if (ipa.isNotBlank()) Text(ipa, color = p.textSecondary, fontSize = 17.sp, textAlign = TextAlign.Center)
                        state.voiceHint?.let { Text(it, fontSize = 13.sp, color = p.textSecondary) }
                        Box(Modifier.fillMaxWidth().heightIn(min = 64.dp), contentAlignment = Alignment.Center) {
                            if (state.cardFlipped) {
                                Text(word.meaningWithPos, color = p.brand, fontWeight = FontWeight.SemiBold,
                                    fontSize = 21.sp, lineHeight = 28.sp, textAlign = TextAlign.Center)
                            } else {
                                Text("轻点卡片看释义", color = p.textSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                    if (landscape) {
                        Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ring()
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { details() }
                        }
                    } else {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                        ) {
                            ring()
                            details()
                        }
                    }
                }
            }
        }
        if (state.answered) {
            Button(onClick = { vm.advanceAnswered(index) }, enabled = active,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("下一题") }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.rateCard(index, false) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    contentPadding = PaddingValues(6.dp), enabled = active,
                    colors = ButtonDefaults.buttonColors(containerColor = p.wrongBg, contentColor = p.wrong),
                ) { Text("← 忘了", fontSize = 16.sp) }
                OutlinedButton(onClick = vm::flipFlashcard, modifier = Modifier.weight(0.8f).heightIn(min = 56.dp),
                    enabled = active, contentPadding = PaddingValues(6.dp)) { Text("翻面", fontSize = 16.sp) }
                Button(
                    onClick = { vm.rateCard(index, true) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    contentPadding = PaddingValues(6.dp), enabled = active,
                    colors = ButtonDefaults.buttonColors(containerColor = p.correctBg, contentColor = p.correct),
                ) { Text("记得 →", fontSize = 16.sp) }
            }
        }
    }
}
