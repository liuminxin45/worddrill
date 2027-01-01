package com.worddrill.app.ui.practice

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.domain.model.AnswerRecord
import com.worddrill.app.ui.theme.WordDrillThemeTokens

@Composable
internal fun ResultScreen(records: List<AnswerRecord>, retry: () -> Unit, done: () -> Unit) {
    val p = WordDrillThemeTokens.palette
    val words = remember(records) { records.distinctBy { it.wordId } }
    val wrong = remember(words) { words.filterNot { it.correct } }
    Column(Modifier.fillMaxSize().padding(top = 12.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("本次完成", color = p.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("共 ${words.size} 词 · 答对 ${words.size - wrong.size} 词", color = p.textSecondary)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (wrong.isNotEmpty()) item { Text("需要巩固 · ${wrong.size} 词", color = p.brand) }
            items(wrong, key = { it.wordId }) { record ->
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = p.surface) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        FitWord(record.word, Modifier.weight(1f), maxSp = 18)
                        Text(record.meaning, Modifier.weight(1f), color = p.textSecondary, lineHeight = 24.sp)
                    }
                }
            }
        }
        if (wrong.isNotEmpty()) {
            Button(onClick = retry, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                Text("再练这 ${wrong.size} 词")
            }
        }
        OutlinedButton(onClick = done, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text("回到首页") }
    }
}
