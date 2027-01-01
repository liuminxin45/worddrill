package com.worddrill.app.daily

import androidx.compose.foundation.layout.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val disclosure = "每天约 3:00 向 Neo 的私人后台（neo.io，韩国）发送前一天的刷词数、去重数、答对和超时次数、用时及轮数，附日期和随机标识。\n\n仅统计开启后的练习，不发逐题记录。可随时关闭，已发汇总会保留。"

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
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<SummaryState?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    LaunchedEffect(ctx) {
        state = withContext(Dispatchers.IO) { DailySummary.read(ctx) }
    }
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
    SummaryToggle(
        checked = state?.enabled == true,
        enabled = state != null && !busy,
        onChange = { enable ->
            note = ""
            if (enable) confirm = true else choose(false)
        },
    )
    if (confirm) {
        ConsentDialog(
            busy, note,
            onChoose = { if (it) choose(true) else { note = ""; confirm = false } },
            onDismiss = { note = ""; confirm = false },
        )
    } else if (note.isNotEmpty()) {
        Text(note, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun SummaryToggle(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val p = WordDrillThemeTokens.palette
    Surface(color = p.surface, shape = RoundedCornerShape(18.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("每日学习汇总", Modifier.weight(1f), color = p.textPrimary, fontWeight = FontWeight.Medium)
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = onChange,
                modifier = Modifier.semantics { contentDescription = "每日学习汇总" },
            )
        }
    }
}
