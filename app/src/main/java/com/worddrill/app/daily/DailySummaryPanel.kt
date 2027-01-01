package com.worddrill.app.daily

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val disclosure = "开启后，每天约凌晨 3 点把前一天的汇总发到 Neo 的私人后台（neo.io，韩国）。\n\n仅含日期、随机代号、刷词次数、去重词数、答对和超时次数、作答时长、完成轮数。不会上传单词、逐题答案、设备型号或账号。\n\n只统计同意后的练习。可随时在设置里关闭，已发送的汇总会保留。选「仅本机」也能正常刷词。"

@Composable
private fun ConsentDialog(busy: Boolean, note: String, onChoose: (Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("每日学习汇总") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(disclosure)
            if (note.isNotEmpty()) Text(note, color = MaterialTheme.colorScheme.error)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        } },
        dismissButton = { TextButton(enabled = !busy,onClick = { onChoose(false) }) { Text("仅本机") } },
        confirmButton = { TextButton(enabled = !busy,onClick = { onChoose(true) }) { Text("同意并开启") } },
    )
}

/** No request or identifier generation until an affirmative choice has been stored locally. */
@Composable
internal fun SummaryConsent() {
    if (!DailySummary.available) return
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<SummaryState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { state = withContext(Dispatchers.IO) { DailySummary.read(ctx) } }
    if (state?.decided != false) return
    fun choose(enable: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                state = withContext(Dispatchers.IO) { DailySummary.choose(ctx, enable); DailySummary.read(ctx) }
            } catch (_: Exception) { note = "设置未能保存，请重试。" }
            finally { busy = false }
        }
    }
    ConsentDialog(busy,note,::choose) { choose(false) }
}

@Composable
internal fun DailySummaryPanel() {
    if (!DailySummary.available) return
    val ctx = LocalContext.current.applicationContext
    val p = WordDrillThemeTokens.palette
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<SummaryState?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            state = withContext(Dispatchers.IO) { DailySummary.read(ctx) }
            delay(1500L)
        }
    }
    val current = state
    fun choose(enabled: Boolean) {
        if (busy) return
        busy = true
        note = ""
        scope.launch {
            try {
                state = withContext(Dispatchers.IO) { DailySummary.choose(ctx,enabled); DailySummary.read(ctx) }
                confirm = false
            } catch (_: Exception) { note = "设置未能保存，请重试。" }
            finally { busy = false }
        }
    }
    Surface(color = p.surface,shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("每日学习汇总",color = p.textPrimary,fontWeight = FontWeight.Medium)
                    Text(if (current?.enabled == true) "已开启 · 03:00" else "未开启", color = p.textSecondary,fontSize = 13.sp)
                }
                Switch(checked = current?.enabled == true,enabled = current != null && !busy,
                    onCheckedChange = { if (it) confirm = true else choose(false) })
            }
            if (current?.enabled == true) {
                Text("设备代号：${current.pseudonym}",fontSize = 13.sp,color = p.textSecondary)
                Text(current.message,fontSize = 13.sp,color = p.textSecondary)
                OutlinedButton(onClick = {
                    if (!busy) {
                        busy = true
                        note = ""
                        scope.launch {
                            note = withContext(Dispatchers.IO) {
                                runCatching {
                                    if (DailySummary.manual(ctx)) "已请求同步，结果将在此更新。"
                                    else "暂无可同步的昨日数据，今日数据仍保留在本机。"
                                }.getOrDefault("未能请求同步，请稍后重试。")
                            }
                            busy = false
                        }
                    }
                }, enabled = !busy) { Text("立即同步") }
                Text("仅上传汇总；逐题记录保留在本机。",fontSize = 13.sp,color = p.textSecondary)
            }
            if (note.isNotEmpty()) Text(note,fontSize = 13.sp,color = p.textSecondary)
        }
    }
    if (confirm) ConsentDialog(busy,note,onChoose = { if (it) choose(true) else confirm = false },
        onDismiss = { confirm = false })
}
