package com.worddrill.app.daily

import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
internal fun DailyMailPanel() {
    val context = LocalContext.current.applicationContext
    val p = WordDrillThemeTokens.palette
    var expanded by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<MailSummary?>(null) }
    LaunchedEffect(expanded) { state = withContext(Dispatchers.IO) { DailyMail.snapshot(context) } }
    Surface(color = p.surface, shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().clickable { expanded = true }.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("学习日报", Modifier.weight(1f), color = p.textPrimary, fontWeight = FontWeight.Medium)
            Text(when (state?.enabled) {
                true -> "03:00 · 已开启  ›"
                false -> "未开启  ›"
                null -> "›"
            }, color = p.textSecondary, fontSize = 13.sp)
        }
    }
    val current = state
    if (expanded && current != null) {
        MailDialog(current, { expanded = false }, { state = it })
    }
}

private fun address(input: String): String {
    val raw = input.trim().lowercase(Locale.ROOT)
    return if ('@' in raw || raw.isEmpty()) raw else "$raw@qq.com"
}

@Composable
private fun MailDialog(state: MailSummary, close: () -> Unit, change: (MailSummary) -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    // Neither the authentication code nor the addresses enter Bundle/saved instance state.
    var user by remember { mutableStateOf("") }
    var recipient by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val from = address(user)
    val to = address(recipient).ifEmpty { from }
    val account = MailAccount(from, to, code)
    fun edit() { note = ""; preview = false }
    fun perform(test: Boolean = false) {
        if (busy) return
        busy = true
        note = ""
        scope.launch {
            note = withContext(Dispatchers.IO) {
                try {
                    when {
                        test -> {
                            QqSmtp.send(account, Letter("速刷单词 · 日报测试",
                                "这是一封由你在设备上手动发起的测试邮件，不含设备信息和学习记录。"))
                            "测试邮件已提交给 QQ 邮箱，请检查收件箱。"
                        }
                        state.enabled -> { DailyMail.disable(ctx); "已关闭并清除邮箱配置。" }
                        else -> { DailyMail.enable(ctx, account); "日报已开启。" }
                    }
                } catch (e: Exception) {
                    if (test) DailyMail.reason(e) else "未完成设置，请检查设备安全存储后重试。"
                }
            }
            if (!test) {
                val latest = withContext(Dispatchers.IO) { DailyMail.snapshot(ctx) }
                change(latest)
                if (latest.enabled != state.enabled) {
                    code = ""
                    preview = false
                    recipient = ""
                    user = ""
                }
            }
            busy = false
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("学习日报") },
        text = {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            DisposableEffect(window) {
                window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                onDispose { }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("每天 03:00（手机时间）发送前一天的学习记录。休眠或断网可能延迟，恢复后补发。",
                    style = MaterialTheme.typography.bodyMedium)
                when {
                    state.enabled -> {
                        if (state.to.isNotEmpty()) Text("收件人：${state.to}", fontWeight = FontWeight.SemiBold)
                        Text(state.message)
                        Text("含全部词库的逐题明细、设备型号和版本。更改邮箱请先关闭，关闭将移除本机授权码及待发任务。")
                    }
                    preview -> {
                        Text("发件人：$from\n收件人：$to", fontWeight = FontWeight.SemiBold)
                        Text("主题：速刷单词 · 日期 学习日报\n正文：刷词次数、去重数、正确率、超时、用时、手机品牌和型号、Android 和应用版本。")
                        Text("CSV 附件：本机当日全部答题时间、词库名、词条、释义、模式、结果、所选答案、耗时、下次复习、遗忘次数、轮次和记录编号，含自建词库。不发笔记或设备唯一标识。")
                        Text("从今天的记录开始，明天首次发送。即使没练习也发零记录日报。请确认设备使用者同意分享，且邮箱无误。")
                        OutlinedButton(onClick = { perform(test = true) }, enabled = !busy,
                            modifier = Modifier.fillMaxWidth()) { Text("向上方收件人发送无数据测试邮件") }
                    }
                    else -> {
                        OutlinedTextField(user, { user = it; edit() }, label = { Text("发件 QQ 号或 QQ 邮箱") },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        OutlinedTextField(code, { code = it.filterNot(Char::isWhitespace); edit() },
                            visualTransformation = PasswordVisualTransformation(),
                            label = { Text("SMTP 授权码") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        Text("在 QQ 邮箱设置中开启 SMTP 并获取授权码，不要填登录密码。授权码只在本机加密保存。", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(recipient, { recipient = it; edit() },
                            label = { Text("收件 QQ 号或邮箱（选填）") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        Text("默认发给自己。仅支持 @qq.com 地址。", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (note.isNotEmpty()) Text(note, color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { if (preview) edit() else close() }) {
                Text(if (preview) "返回修改" else "完成")
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                when {
                    state.enabled || preview -> perform()
                    account.valid -> { note = ""; preview = true }
                    else -> note = "请检查 QQ 邮箱地址及 SMTP 授权码格式。"
                }
            }) { Text(when {
                state.enabled -> "关闭并清除"
                preview -> "同意并开启"
                else -> "预览日报"
            }) }
        },
    )
}
