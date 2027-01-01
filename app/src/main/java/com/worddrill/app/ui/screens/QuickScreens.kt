package com.worddrill.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.data.prefs.SettingsSnapshot
import com.worddrill.app.di.AppContainer
import com.worddrill.app.domain.model.Accent
import com.worddrill.app.domain.model.Book
import com.worddrill.app.ui.MainUiState
import com.worddrill.app.ui.theme.WordDrillThemeTokens

@Composable
internal fun QuickHome(
    state: MainUiState,
    onSelect: (Book) -> Unit,
    onImport: () -> Unit,
    onStart: (Int, Boolean) -> Unit,
    onMore: () -> Unit,
) {
    val p = WordDrillThemeTokens.palette
    val book = state.selectedBook
    var choosing by remember { mutableStateOf(false) }
    var count by rememberSaveable { mutableStateOf(100) }
    val fresh = state.mastery.untouched
    val repeat = fresh == 0
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        val height = maxHeight
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = height).padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("速刷单词", Modifier.weight(1f), color = p.textPrimary,
                    fontSize = 24.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onImport) { Text("导入 TXT") }
            }
            Spacer(Modifier.weight(1f))
            Text("今日已答", color = p.textSecondary, fontSize = 15.sp)
            Text("${state.summary.todayAnswered} 题", color = p.brand,
                fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Box {
                Surface(
                    onClick = { choosing = true }, enabled = state.books.isNotEmpty(),
                    shape = RoundedCornerShape(18.dp), color = p.surface,
                ) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(book?.name ?: "请选择词库", color = p.textPrimary,
                                fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Text(when {
                                book == null -> "支持导入自己的词表"
                                repeat -> "共 ${book.wordCount} 词 · 随机复习"
                                else -> "共 ${book.wordCount} 词 · 剩余 $fresh 个新词"
                            }, color = p.textSecondary, fontSize = 13.sp)
                        }
                        Text("切换 ▾", color = p.brand)
                    }
                }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    state.books.forEach { entry ->
                        DropdownMenuItem(
                            text = { Text("${entry.name} · ${entry.wordCount}") },
                            onClick = { choosing = false; onSelect(entry) },
                        )
                    }
                }
            }
            Text("每轮词数", color = p.textSecondary)
            ChoiceRow(listOf(100, 300, 1000, 0), count, { if (it == 0) "全部" else it.toString() }) { count = it }
            Button(
                onClick = {
                    val available = if (repeat) book?.wordCount ?: 0 else fresh
                    onStart(if (count == 0) available else minOf(count, available), repeat)
                },
                enabled = book != null && book.wordCount > 0 && !state.loading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Text(if (repeat) "开始复习 · 英译汉" else "开始速刷 · 英译汉", fontSize = 18.sp)
            }
            TextButton(onClick = onMore, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("更多练习方式", color = p.textSecondary)
            }
        }
    }
}

@Composable
internal fun QuickSettings(
    container: AppContainer,
    settings: SettingsSnapshot,
    onAccent: (Accent) -> Unit,
    onNotice: (String) -> Unit,
    onMore: () -> Unit,
) {
    val p = WordDrillThemeTokens.palette
    val voice = container.ttsManager
    DisposableEffect(voice) { onDispose { voice.stop() } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text("设置", color = p.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("自动发音", color = p.textPrimary, fontSize = 18.sp)
                Text("关闭后仍可点英文重听", color = p.textSecondary, fontSize = 13.sp)
            }
            Switch(checked = settings.ttsEnabled, onCheckedChange = {
                if (!it) voice.stop()
                container.settingsStore.setTtsEnabled(it)
            })
        }
        Text("口音", color = p.textSecondary)
        ChoiceRow(listOf(Accent.US, Accent.UK), settings.accent, { it.label }) {
            onAccent(it)
            voice.refreshVoice()
        }
        Text("语速", color = p.textSecondary)
        ChoiceRow(listOf(0.75f, 1f, 1.25f), settings.speechRate, { "$it×" }) {
            container.settingsStore.setSpeechRate(it)
            voice.refreshVoice()
        }
        OutlinedButton(onClick = {
            voice.refreshEngine()
            voice.speakIgnoringToggle("example", onNotice)
        }, modifier = Modifier.fillMaxWidth()) { Text("试听  example") }
        Text("没有声音？检查系统的英语语音数据，或在更多设置里查看离线语音包。",
            color = p.textSecondary, fontSize = 14.sp)
        TextButton(onClick = onMore, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("更多设置与备份")
        }
    }
}

@Composable
private fun <T> ChoiceRow(options: List<T>, current: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val p = WordDrillThemeTokens.palette
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { value ->
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = if (current == value) p.brand else p.surface,
                contentColor = if (current == value) androidx.compose.ui.graphics.Color.White else p.textPrimary,
            ) {
                Box(Modifier.clickable { onSelect(value) }.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    Text(label(value), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
