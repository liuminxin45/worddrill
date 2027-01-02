package com.worddrill.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.di.AppContainer
import com.worddrill.app.daily.StudyReport
import com.worddrill.app.daily.StudyDay
import kotlinx.coroutines.delay
import com.worddrill.app.domain.model.Book
import com.worddrill.app.ui.MainUiState
import com.worddrill.app.ui.practice.QuietModeEntry
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import com.worddrill.app.util.TextFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun MineScreen(
    container: AppContainer,
    state: MainUiState,
    onBack: () -> Unit,
    onSelect: (Book) -> Unit,
    onImport: () -> Unit,
    refresh: () -> Unit,
    notice: (String) -> Unit,
) {
    val p = WordDrillThemeTokens.palette
    val context = LocalContext.current
    val yesterday by produceState<String?>(null, container, state.summary.totalAnswered) {
        while (true) {
            val cal = StudyDay()
            val now = System.currentTimeMillis()
            value = withContext(container.dispatchers.io) {
                try {
                    StudyReport.localYesterday(container.wordDb.readableDatabase, now, cal)
                } catch (_: android.database.SQLException) {
                    "昨日记录读取失败"
                }
            }
            delay((cal.bounds(cal.date(now)).second - now).coerceAtLeast(1_000L))
        }
    }
    val scope = rememberCoroutineScope()
    var doc by remember { mutableStateOf<String?>(null) }
    var credits by remember { mutableStateOf<List<String>?>(null) }
    var backupOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf<Book?>(null) }
    var deleting by remember { mutableStateOf<Book?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            runCatching {
                val text = container.backupRepository.exportBackupJson()
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri)).use {
                        it.write(text.toByteArray(Charsets.UTF_8))
                    }
                }
            }.onSuccess { notice("备份已导出") }
                .onFailure { notice("导出失败：${it.message}") }
            busy = false
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            runCatching {
                val text = withContext(Dispatchers.IO) { TextFiles.read(context, uri, limit = 16 * 1024 * 1024) }
                container.backupRepository.importBackupJson(text)
            }.onSuccess { refresh(); notice(it) }
                .onFailure { notice("恢复失败：${it.message}") }
            busy = false
        }
    }
    BackHandler(enabled = doc != null || credits != null || busy) {
        if (!busy) { doc = null; credits = null }
    }
    val lines = credits
    if (lines != null) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            TextButton(onClick = { credits = null }) { Text("返回设置") }
            Text("录音来源", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(lines) { line ->
                    SelectionContainer { Text(line, color = p.textSecondary, fontSize = 13.sp, lineHeight = 19.sp) }
                }
            }
        }
        return
    }
    val content = doc
    if (content != null) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            TextButton(onClick = { doc = null }) { Text("返回设置") }
            SelectionContainer {
                Text(content, Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                    color = p.textPrimary, lineHeight = 23.sp)
            }
        }
        return
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("设置", Modifier.weight(1f), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 25.sp)
            TextButton(onClick = onBack, enabled = !busy) { Text("完成") }
        }
        Surface(color = p.surface, shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("累计已刷 ${state.summary.totalAnswered} 个单词", color = p.brand,
                    fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
                yesterday?.let { Text(it, color = p.textSecondary, fontSize = 13.sp, lineHeight = 19.sp) }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = p.divider)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(top = 8.dp)) {
                        Text(state.selectedBook?.name.orEmpty(), color = p.textPrimary, fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text("已刷 ${state.memory.completed} 轮 · 本轮 ${state.memory.covered} 词",
                            color = p.textSecondary, fontSize = 13.sp)
                    }
                    TextButton(
                        enabled = !busy && !state.loading && (state.memory.completed > 0 || state.memory.covered > 0),
                        onClick = { resetting = state.selectedBook },
                    ) { Text("重置轮次") }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("词库", Modifier.weight(1f), color = p.textSecondary)
            TextButton(onClick = onImport, enabled = !busy) { Text("导入 TXT") }
        }
        Surface(color = p.surface, shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                state.books.forEachIndexed { i, book ->
                    if (i > 0) HorizontalDivider(color = p.divider)
                    val chosen = book.id == state.selectedBook?.id
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).selectable(chosen, enabled = !busy && !state.loading,
                                role = Role.RadioButton) { onSelect(book) }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = chosen, onClick = null)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(book.name, color = if (chosen) p.brand else p.textPrimary, fontWeight = FontWeight.SemiBold)
                                Text("${book.wordCount} 词", color = p.textSecondary, fontSize = 13.sp)
                            }
                        }
                        if (!book.builtin) TextButton(onClick = { deleting = book }, enabled = !busy) {
                            Text("删除", color = p.wrong)
                        }
                    }
                }
            }
        }
        QuietModeEntry()
        com.worddrill.app.daily.DailySummaryPanel()
        Surface(color = p.surface, shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth()) {
                Text("学习数据备份", Modifier.fillMaxWidth().clickable { backupOpen = !backupOpen }.padding(18.dp),
                    color = p.textPrimary)
                if (backupOpen) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(enabled = !busy, onClick = { export.launch("WordDrill-${System.currentTimeMillis()}.json") }) { Text("导出备份") }
                        TextButton(enabled = !busy, onClick = { restore.launch(arrayOf("application/json", "*/*")) }) { Text("合并备份") }
                    }
                }
                HorizontalDivider(color = p.divider)
                Text("录音来源", Modifier.fillMaxWidth().clickable(enabled = !busy) {
                    scope.launch {
                        credits = withContext(Dispatchers.IO) {
                            runCatching {
                                context.assets.open("credits.txt").bufferedReader().useLines { rows ->
                                    rows.filter { it.isNotBlank() }.toList()
                                }
                            }.getOrElse { listOf("未找到录音署名文件") }
                        }
                    }
                }.padding(18.dp), color = p.textPrimary)
                HorizontalDivider(color = p.divider)
                Text("隐私与署名", Modifier.fillMaxWidth().clickable(enabled = !busy) {
                    scope.launch {
                        doc = withContext(Dispatchers.IO) {
                            listOf("privacy.md", "license.md").joinToString("\n\n") { name ->
                                runCatching { context.assets.open(name).bufferedReader().use { it.readText() } }
                                    .getOrDefault("无法读取文件：$name")
                            }
                        }
                    }
                }.padding(18.dp), color = p.textPrimary)
            }
        }
        UpdateRow(!busy, notice)
    }
    resetting?.let { book ->
        AlertDialog(
            onDismissRequest = { resetting = null },
            title = { Text("确定重置轮次？") },
            text = { Text("「${book.name}」轮次和本轮进度将归零，无法撤销。保留学习记录。") },
            dismissButton = { TextButton(onClick = { resetting = null }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    resetting = null
                    busy = true
                    scope.launch {
                        runCatching { container.reviewRepository.resetRounds(book.id) }
                            .onSuccess { refresh(); notice("本词库轮次已重置") }
                            .onFailure { notice("重置失败：${it.message}") }
                        busy = false
                    }
                }) { Text("确认重置", color = p.wrong) }
            },
        )
    }
    deleting?.let { book ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除「${book.name}」？") },
            text = { Text("词库和复习进度将删除，无法撤销。累计统计与已答记录保留。") },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    busy = true
                    scope.launch {
                        runCatching { container.wordBookRepository.deleteBook(book.id) }
                            .onSuccess { refresh() }.onFailure { notice("删除失败：${it.message}") }
                        busy = false
                    }
                }) { Text("删除", color = p.wrong) }
            },
        )
    }
}
