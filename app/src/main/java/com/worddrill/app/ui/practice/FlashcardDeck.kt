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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.R
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import kotlin.math.abs

@Composable
internal fun FlashcardDeck(state: PracticeSessionUiState, vm: PracticeSessionViewModel) {
    val item = state.currentItem ?: return
    val index = state.currentIndex
    val word = item.word
    val p = WordDrillThemeTokens.palette
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    Column(Modifier.fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        key(index, word.id) {
            var drag by remember { mutableFloatStateOf(0f) }
            val x by animateFloatAsState(drag, tween(if (drag == 0f) 100 else 0), label = "swipe")
            val stroke = when {
                drag >= threshold -> p.correct
                drag <= -threshold -> p.wrong
                else -> p.divider
            }
            Surface(
                shape = RoundedCornerShape(26.dp), color = p.surface, border = BorderStroke(1.dp, stroke),
                modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                    translationX = x
                    rotationZ = (x / threshold * 3f).coerceIn(-8f, 8f)
                }.pointerInput(index, word.id, threshold) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, amount -> drag += amount },
                        onDragCancel = { drag = 0f },
                        onDragEnd = {
                            if (abs(drag) >= threshold) vm.rateCard(index, drag > 0f)
                            drag = 0f
                        },
                    )
                }.clickable(onClickLabel = "翻面", onClick = vm::flipFlashcard),
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp)) {
                    val height = maxHeight
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Spacer(Modifier.weight(1f))
                        FitWord(word.text, Modifier.clickable(onClickLabel = "重听单词", onClick = vm::speakCurrent))
                        val ipa = word.phoneticUs.ifBlank { word.phoneticUk }
                        if (ipa.isNotBlank()) Text(ipa, color = p.textSecondary, fontSize = 18.sp, textAlign = TextAlign.Center)
                        TextButton(onClick = vm::speakCurrent) {
                            Icon(painterResource(R.drawable.ic_volume_up), null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重听")
                        }
                        state.voiceHint?.let { Text(it, fontSize = 13.sp, color = p.textSecondary) }
                        if (state.cardFlipped) {
                            HorizontalDivider(color = p.divider)
                            Text(word.meaningWithPos, color = p.brand, fontWeight = FontWeight.SemiBold,
                                fontSize = 23.sp, lineHeight = 32.sp, textAlign = TextAlign.Center)
                        }
                        Spacer(Modifier.weight(1f))
                        Text(if (state.cardFlipped) "轻点卡片收起释义" else "轻点卡片看释义",
                            color = p.textSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.rateCard(index, false) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                contentPadding = PaddingValues(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.wrongBg, contentColor = p.wrong),
            ) { Text("← 忘了", fontSize = 16.sp) }
            OutlinedButton(onClick = vm::flipFlashcard, modifier = Modifier.weight(0.8f).heightIn(min = 56.dp),
                contentPadding = PaddingValues(6.dp)) { Text("翻面", fontSize = 16.sp) }
            Button(
                onClick = { vm.rateCard(index, true) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                contentPadding = PaddingValues(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.correctBg, contentColor = p.correct),
            ) { Text("记得 →", fontSize = 16.sp) }
        }
    }
}
