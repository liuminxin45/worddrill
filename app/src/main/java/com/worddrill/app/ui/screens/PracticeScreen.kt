package com.worddrill.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.R
import com.worddrill.app.domain.model.PracticeMode
import com.worddrill.app.domain.scheduler.MemorySummary
import com.worddrill.app.domain.scheduler.RecallPlan
import com.worddrill.app.ui.MainUiState
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PracticeScreen(
    state: MainUiState,
    count: Int,
    changeCount: (Int) -> Unit,
    onSettings: () -> Unit,
    onStart: (PracticeMode) -> Unit,
) {
    val p = WordDrillThemeTokens.palette
    val size = state.selectedBook?.wordCount ?: 0
    val ready = !state.loading && size > 0
    val memory = state.memory
    val due = state.summary.dueReview
    val reviewOnly = count == RecallPlan.DUE_ONLY
    var explain by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ready, due, reviewOnly) {
        if (ready && due == 0 && reviewOnly) changeCount(100)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("速刷单词", Modifier.weight(1f), color = p.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onSettings) {
                Icon(painterResource(R.drawable.ic_nav_mine), null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("设置")
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            state.selectedBook?.name ?: if (state.loading) "正在读取…" else "请在设置中选择或导入词库",
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = p.textPrimary,
            fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("已刷 ${memory.completed} 轮", color = p.brand, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            Text("本轮 ${memory.covered} / $size", color = p.textSecondary, fontSize = 14.sp)
        }
        LinearProgressIndicator(
            progress = { if (size == 0) 0f else (memory.covered.toFloat() / size).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp), color = p.brand, trackColor = p.brandContainer,
            strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
        )
        MemoryPanel(memory, onExplain = { explain = true })
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 44.dp)) {
            Column(Modifier.weight(1f)) {
                Text("今日已答 ${state.summary.todayAnswered} 题", color = p.textPrimary, fontWeight = FontWeight.Medium)
                val upcoming = memory.nextDue?.let {
                    "下次复习 " + SimpleDateFormat("M/d HH:mm", Locale.CHINA).format(Date(it))
                }
                Text(if (due > 0) "到期 $due 词" else upcoming ?: "暂无到期复习",
                    color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
            }
            if (due > 0) {
                FilterChip(
                    selected = reviewOnly, onClick = { changeCount(if (reviewOnly) 100 else RecallPlan.DUE_ONLY) },
                    label = { Text("只刷到期") }, shape = RoundedCornerShape(16.dp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            when {
                reviewOnly -> "本次只复习 · $due 词"
                due > 0 -> "本次词数 · 自动穿插到期词"
                else -> "本次词数"
            },
            color = p.textSecondary, fontSize = 14.sp,
        )
        CountChooser(count, changeCount)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((mode, title) in listOf(PracticeMode.FLASHCARD to "闪卡快刷", PracticeMode.EN_ZH to "英译汉")) {
                Button(
                    onClick = { onStart(mode) }, enabled = ready && (!reviewOnly || due > 0),
                    modifier = Modifier.weight(1f).heightIn(min = 64.dp).fillMaxHeight(),
                    shape = RoundedCornerShape(18.dp), contentPadding = PaddingValues(8.dp),
                ) {
                    Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text("词量是怎么估算的？") },
            text = {
                Text(
                    "只估算当前词库，不代表考试分数。每个词最多计 1，答错或超时暂计 0。答对后随时间衰减，到复习时间约计 0.85。重复刷同一个词不会叠加。\n\n" +
                        "首次忘记约 10 分钟后复习，再忘缩至 5 分钟、2 分钟。按期答对，间隔逐步拉长到 1、2、4、7、15、30、60 天；忘得多，恢复期更短间隔。提前刷对不跳级。\n\n" +
                        "每词答过一次就算一轮，不要求全对。两种模式共享进度。曲线按小时或每天结束时估算，末点为现在。",
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { explain = false }) { Text("知道了") } },
        )
    }
}

@Composable
private fun MemoryPanel(memory: MemorySummary, onExplain: () -> Unit) {
    val p = WordDrillThemeTokens.palette
    var range by rememberSaveable { mutableIntStateOf(7) }
    val values = when (range) {
        1 -> memory.day
        7 -> memory.month.takeLast(7)
        else -> memory.month
    }
    val delta = memory.current - (values.firstOrNull() ?: memory.current)
    Surface(color = p.surface, shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onExplain, contentPadding = PaddingValues(0.dp)) {
                    Text("预计记得 ⓘ", color = p.textSecondary, fontSize = 14.sp)
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.selectableGroup()) {
                    for ((value, label) in listOf(1 to "24时", 7 to "7天", 30 to "30天")) {
                        val active = value == range
                        Surface(
                            color = if (active) p.brandContainer else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Box(
                                Modifier.selectable(active, role = Role.RadioButton) { range = value }
                                    .sizeIn(minWidth = 44.dp, minHeight = 40.dp).padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(label, color = if (active) p.brand else p.textSecondary, fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(memory.current.toString(), color = p.brand, fontWeight = FontWeight.Bold,
                    fontSize = 34.sp, lineHeight = 40.sp)
                Text("  词", color = p.textSecondary, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                if (delta != 0) {
                    Text("净变化 " + (if (delta > 0) "+" else "") + delta, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, color = if (delta > 0) p.correct else p.textSecondary)
                }
            }
            RecallGraph(values)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (range == 1) "24 小时前" else "${range - 1} 天前", color = p.textSecondary, fontSize = 12.sp)
                Text("现在", color = p.textSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun RecallGraph(points: List<Int>) {
    val p = WordDrillThemeTokens.palette
    val peak = (points.maxOrNull() ?: 0).coerceAtLeast(1)
    val description = "估算词量从 ${points.firstOrNull() ?: 0} 到 ${points.lastOrNull() ?: 0} 词"
    Canvas(Modifier.fillMaxWidth().height(78.dp).padding(horizontal = 5.dp, vertical = 10.dp)
        .semantics { contentDescription = description }) {
        if (points.size < 2) return@Canvas
        for (n in 0..2) {
            val y = size.height * n / 2
            drawLine(p.divider, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
        val path = Path()
        var tip = Offset.Zero
        points.forEachIndexed { i, count ->
            val x = size.width * i / points.lastIndex
            val y = size.height * (1f - count.toFloat() / peak)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            tip = Offset(x, y)
        }
        val area = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(area, Brush.verticalGradient(listOf(p.brand.copy(alpha = .17f), p.brand.copy(alpha = 0f))))
        drawPath(path, p.brand, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(p.brand, 4.dp.toPx(), tip)
    }
}
