package com.worddrill.app.ui.practice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worddrill.app.ui.theme.WordDrillThemeTokens

/**
 * Only protect our visible window. Notification policy and global interruption filters
 * intentionally stay untouched, even if the app process is killed mid-session.
 */
@Composable
internal fun QuietPractice(onInterrupted: () -> Unit) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        val window = activity.window
        if (Build.VERSION.SDK_INT >= 31) runCatching { window.setHideOverlayWindows(true) }
        val release = runCatching { speechFocus(activity, onInterrupted) }.getOrNull()
        onDispose {
            runCatching { release?.invoke() }
            if (Build.VERSION.SDK_INT >= 31) runCatching { window.setHideOverlayWindows(false) }
        }
    }
}

@Suppress("DEPRECATION")
private fun speechFocus(context: Context, onInterrupted: () -> Unit): () -> Unit {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val listener = AudioManager.OnAudioFocusChangeListener { if (it < 0) onInterrupted() }
    val gain = AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
    if (Build.VERSION.SDK_INT >= 26) {
        val request = AudioFocusRequest.Builder(gain)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener(listener)
            .build()
        audio.requestAudioFocus(request)
        return { audio.abandonAudioFocusRequest(request) }
    }
    audio.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, gain)
    return { audio.abandonAudioFocus(listener) }
}

@Composable
internal fun QuietModeEntry() {
    val context = LocalContext.current
    val p = WordDrillThemeTokens.palette
    Surface(
        onClick = {
            // Some OEMs do not expose a dedicated DND panel.
            val opened = listOf("android.settings.ZEN_MODE_SETTINGS", Settings.ACTION_SOUND_SETTINGS)
                .any { action -> runCatching { context.startActivity(Intent(action)) }.isSuccess }
            if (!opened) Toast.makeText(context, "从手机快捷面板开启勿扰", Toast.LENGTH_SHORT).show()
        },
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = p.surface,
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("系统勿扰", fontWeight = FontWeight.SemiBold, color = p.textPrimary)
                Text("如需隐藏通知横幅，请在系统中开启并限时。", fontSize = 13.sp,
                    lineHeight = 18.sp, color = p.textSecondary)
            }
            Text("›", color = p.textSecondary, fontSize = 23.sp, modifier = Modifier.padding(start = 8.dp))
        }
    }
}
