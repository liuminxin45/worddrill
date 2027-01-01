package com.worddrill.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.R
import com.worddrill.app.domain.model.PracticeMode
import com.worddrill.app.ui.MainUiState
import com.worddrill.app.ui.theme.WordDrillThemeTokens

@Composable
internal fun PracticeScreen(
    state: MainUiState,
    count: Int,
    changeCount: (Int) -> Unit,
    onSettings: () -> Unit,
    onStart: (PracticeMode) -> Unit,
) {
    val p = WordDrillThemeTokens.palette
    val ready = !state.loading && (state.selectedBook?.wordCount ?: 0) > 0
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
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
        Text("今日已答", color = p.textSecondary)
        Text("${state.summary.todayAnswered} 题", color = p.brand, fontSize = 48.sp, lineHeight = 58.sp, fontWeight = FontWeight.Bold)
        if (ready) {
            Text(state.selectedBook?.name.orEmpty(), maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                fontSize = 18.sp, color = p.textPrimary, fontWeight = FontWeight.SemiBold)
        }
        Text(
            when {
                state.loading -> "正在读取…"
                !ready -> "请在设置中选择或导入词库"
                state.mastery.untouched > 0 -> "剩余 ${state.mastery.untouched} 个新词"
                else -> "本词库已刷完 · 随机复习"
            },
            color = p.textSecondary,
        )
        Spacer(Modifier.weight(1f))
        Text("每轮词数", color = p.textSecondary)
        CountChooser(count, changeCount)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onStart(PracticeMode.FLASHCARD) }, enabled = ready,
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp), shape = RoundedCornerShape(18.dp),
        ) { Text("闪卡快刷", fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
        OutlinedButton(
            onClick = { onStart(PracticeMode.EN_ZH) }, enabled = ready,
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp), shape = RoundedCornerShape(18.dp),
        ) { Text("英译汉", fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
    }
}
