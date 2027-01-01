package com.worddrill.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.di.AppContainer
import com.worddrill.app.domain.model.Book
import com.worddrill.app.domain.parser.VocabEntry
import com.worddrill.app.domain.parser.VocabMarkdownParser
import com.worddrill.app.ui.practice.FitWord
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import com.worddrill.app.util.TextFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ImportScreen(
    container: AppContainer,
    books: List<Book>,
    initialSharedText: String?,
    initialUri: Uri?,
    onBack: () -> Unit,
    onImported: (Long, String) -> Unit,
    onNotice: (String) -> Unit,
) {
    val context = LocalContext.current
    val p = WordDrillThemeTokens.palette
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("自建词库") }
    var target by remember { mutableStateOf<Long?>(null) }
    var entries by remember { mutableStateOf<List<VocabEntry>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var paste by remember { mutableStateOf(false) }
    var raw by remember { mutableStateOf("") }

    fun parse(uri: Uri?, text: String) {
        busy = true
        entries = emptyList()
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val contents = uri?.let { TextFiles.read(context, it) } ?: text
                    val title = uri?.let { TextFiles.displayName(context, it).substringBeforeLast('.') }
                    title to VocabMarkdownParser.parse(contents)
                }
            }.onSuccess { (title, parsed) ->
                if (!title.isNullOrBlank()) name = title
                entries = parsed
                if (parsed.isEmpty()) onNotice("没有识别到单词，请检查每行的英文竖线分隔符")
            }.onFailure { onNotice("读取失败：${it.message}") }
            busy = false
        }
    }

    LaunchedEffect(initialUri, initialSharedText) {
        if (initialUri != null || !initialSharedText.isNullOrBlank()) parse(initialUri, initialSharedText.orEmpty())
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { paste = false; parse(uri, "") }
    }
    BackHandler(enabled = busy) {}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("导入词库", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 23.sp, color = p.textPrimary)
            TextButton(onClick = onBack, enabled = !busy) { Text("取消") }
        }
        Text("每行一个词，用英文竖线分隔。只填要考的意思。", color = p.textSecondary)
        Text("measure | n. | 措施\naccount for | phr. | 占（比例）", color = p.brand, lineHeight = 24.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(modifier = Modifier.weight(1f), enabled = !busy,
                onClick = { open.launch(arrayOf("text/*", "application/octet-stream")) }) { Text("选择文件") }
            OutlinedButton(modifier = Modifier.weight(1f), enabled = !busy,
                onClick = { paste = !paste; entries = emptyList() }) { Text(if (paste) "收起输入" else "粘贴文本") }
        }
        if (paste) {
            OutlinedTextField(raw, { raw = it; entries = emptyList() }, enabled = !busy,
                modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6, label = { Text("词表内容") })
            TextButton(enabled = raw.isNotBlank() && !busy, onClick = { parse(null, raw) }) { Text("预览词表") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (entries.isNotEmpty()) {
            if (books.any { !it.builtin }) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = target == null, onClick = { target = null }, label = { Text("新建词库") })
                    books.filterNot { it.builtin }.forEach { book ->
                        FilterChip(selected = target == book.id, onClick = { target = book.id },
                            label = { Text("追加到${book.name}") })
                    }
                }
            }
            if (target == null) OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("词库名称") })
            Text("识别到 ${entries.size} 词 · 重复词保留第一条", color = p.textSecondary, fontSize = 13.sp)
            entries.take(4).forEach { entry ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FitWord(entry.word, Modifier.weight(1f), maxSp = 17)
                    Text("${entry.pos} ${entry.meaning}".trim(), Modifier.weight(1f), color = p.textSecondary)
                }
            }
            Button(
                enabled = !busy && (target != null || name.isNotBlank()),
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                onClick = {
                    if (busy) return@Button
                    busy = true
                    val bookId = target
                    val title = name.trim()
                    val words = entries
                    scope.launch {
                        runCatching {
                            container.wordBookRepository.importEntries(bookId, if (bookId == null) title else null, words)
                        }.onSuccess { result ->
                            onImported(result.bookId, "已导入 ${result.added} 词" +
                                if (result.skipped > 0) "，跳过 ${result.skipped} 个重复词" else "")
                        }.onFailure { onNotice("导入失败：${it.message}") }
                        busy = false
                    }
                },
            ) { Text("保存并使用") }
        }
    }
}
