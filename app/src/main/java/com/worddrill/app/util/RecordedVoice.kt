package com.worddrill.app.util

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

internal data class Recording(val bundle: String, val offset: Long, val size: Long)

/** The index is app data. Imported text is only ever a lookup key, never a path or URL. */
internal class VoiceIndex(rows: Sequence<String>) {
    private val clips = buildMap<String, Recording> {
        rows.filter { it.isNotBlank() }.forEach { row ->
            val (word, file, offset, size) = row.split('\t')
            put(word, Recording(file, offset.toLong(), size.toLong()))
        }
    }

    operator fun get(text: String): Recording? {
        val key = text.trim().replace('’', '\'')
        // Preserve exact case for IT/it and AD/ad.
        return clips[key] ?: clips[key.lowercase(Locale.ROOT)]
    }
}

/** Single active recording. All decoder operations run off the UI thread, on the same looper. */
class RecordedVoice(context: Context) {
    private val assets = context.applicationContext.assets
    private val main = Handler(Looper.getMainLooper())
    private val worker = Handler(HandlerThread("word-recordings").apply { start() }.looper)
    private val request = AtomicLong()
    private var player: MediaPlayer? = null
    private val index by lazy {
        assets.open("recordings.tsv").bufferedReader().useLines { VoiceIndex(it) }
    }

    init { worker.post { runCatching { index } } }

    private fun release() {
        val old = player ?: return
        player = null
        old.setOnPreparedListener(null)
        old.setOnCompletionListener(null)
        old.setOnErrorListener(null)
        old.release()
    }

    fun stop() {
        request.incrementAndGet()
        worker.post { release() }
    }

    fun play(text: String, onError: (String) -> Unit) {
        val token = request.incrementAndGet()
        fun show(message: String) {
            main.post { if (request.get() == token) onError(message) }
        }
        worker.post {
            if (token != request.get()) return@post
            release()
            try {
                val clip = index[text]
                if (clip == null) {
                    show("此词暂无真人录音")
                    return@post
                }
                if (token != request.get()) return@post
                val next = MediaPlayer()
                player = next
                next.setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                next.setOnErrorListener { p, _, _ ->
                    if (p === player) {
                        release()
                        show("录音播放失败，点单词重试")
                    }
                    true
                }
                next.setOnCompletionListener { if (it === player) release() }
                next.setOnPreparedListener { p ->
                    if (p === player && request.get() == token) {
                        try { p.start() } catch (_: IllegalStateException) {
                            release()
                            show("录音播放失败，点单词重试")
                        }
                    }
                }
                assets.openFd(clip.bundle).use { fd ->
                    check(clip.offset >= 0 && clip.size > 0 && clip.offset + clip.size <= fd.length)
                    next.setDataSource(fd.fileDescriptor, fd.startOffset + clip.offset, clip.size)
                }
                if (token == request.get()) next.prepareAsync() else release()
            } catch (_: Exception) {
                release()
                show("录音不可用，点单词重试")
            }
        }
    }
}
