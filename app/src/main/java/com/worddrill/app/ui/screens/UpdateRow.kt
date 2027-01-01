package com.worddrill.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.BuildConfig
import com.worddrill.app.ui.theme.WordDrillThemeTokens
import com.worddrill.app.util.ApkDownloader
import com.worddrill.app.util.ApkInstaller
import com.worddrill.app.util.Updater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun UpdateRow(enabled: Boolean, notice: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = WordDrillThemeTokens.palette
    var checking by remember { mutableStateOf(false) }
    var offered by remember { mutableStateOf<Updater.Release?>(null) }
    var progress by remember { mutableStateOf<Int?>(null) }
    var grant by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun install(item: Updater.Release) {
        if (progress != null) return
        progress = 0
        job = scope.launch {
            try {
                val apk = ApkDownloader.fetch(ctx, item) { progress = it }
                if (ApkInstaller.needsGrant(ctx)) {
                    grant = true
                } else {
                    ApkInstaller.open(ctx, apk)
                    offered = null
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                offered = null
                notice("更新失败，请重试")
            } finally { progress = null }
        }
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (!ApkInstaller.needsGrant(ctx)) offered?.let { install(it) }
        else { offered = null; notice("未允许安装") }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center) {
        Text("v${BuildConfig.VERSION_NAME}", color = p.textSecondary, fontSize = 13.sp)
        Spacer(Modifier.width(6.dp))
        TextButton(enabled = enabled && !checking && offered == null, onClick = {
            if (ctx.packageName != Updater.APP) {
                notice("预览版不支持升级")
            } else {
                checking = true
                scope.launch {
                    try {
                        offered = Updater.check(ctx)
                        if (offered == null) notice("已是最新版")
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { notice("检查失败，请稍后重试") }
                    finally { checking = false }
                }
            }
        }) {
            Text(when {
                checking -> "检查中…"
                Updater.available(ctx) -> "有新版本"
                else -> "检查更新"
            }, fontSize = 13.sp)
        }
    }
    offered?.let { release ->
        fun close() { job?.cancel(); offered = null; grant = false }
        AlertDialog(
            onDismissRequest = ::close,
            title = { Text(if (grant) "允许安装更新？" else "更新到 ${release.version}？") },
            text = {
                when {
                    grant -> Text("请在系统设置中允许「速刷单词」安装应用。")
                    progress != null -> LinearProgressIndicator(progress = { (progress ?: 0) / 100f }, modifier = Modifier.fillMaxWidth())
                    else -> Text("GitHub · ${android.text.format.Formatter.formatShortFileSize(ctx, release.size)}")
                }
            },
            dismissButton = { TextButton(onClick = ::close) { Text(if (progress == null) "稍后" else "取消") } },
            confirmButton = {
                if (grant) TextButton(onClick = {
                    grant = false
                    try { settings.launch(ApkInstaller.settings(ctx)) }
                    catch (_: Exception) { close(); notice("请在系统设置中允许安装应用") }
                }) { Text("去设置") }
                else if (progress == null) Button(onClick = { install(release) }) { Text("下载更新") }
            },
        )
    }
}
