package com.worddrill.app.daily

import android.content.Context
import android.util.AtomicFile
import androidx.work.*
import com.worddrill.app.BuildConfig
import com.worddrill.app.WordDrillApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

internal data class SummaryState(
    val decided: Boolean = false, val enabled: Boolean = false, val since: Long = 0,
    val token: String = "", val day: String = "", val message: String = "",
) {
    val pseudonym: String get() = if (!enabled) "" else DailySummary.hex(
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.US_ASCII))).take(8)
}

internal object DailySummary {
    private const val TAG = "daily-summary-v1"
    val available: Boolean get() = BuildConfig.SUMMARY_URL.startsWith("https://")
    private fun file(ctx: Context) = AtomicFile(File(ctx.noBackupFilesDir, "summary-v1.json"))
    fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }

    @Synchronized fun read(ctx: Context): SummaryState {
        if (!available) return SummaryState(decided = true)
        return try {
            val data = JSONObject(String(file(ctx).readFully(), Charsets.UTF_8))
            SummaryState(true, data.optBoolean("enabled"), data.optLong("since"),
                data.optString("token"), data.optString("day"), data.optString("message")).let {
                if (it.enabled && (it.since <= 0L || !it.token.matches(Regex("[a-f0-9]{64}")) ||
                    !it.day.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")))) SummaryState() else it
            }
        } catch (_: Exception) { SummaryState() }
    }

    @Synchronized private fun write(ctx: Context, state: SummaryState) {
        val data = JSONObject().put("enabled",state.enabled).put("since",state.since)
            .put("token",state.token).put("day",state.day).put("message",state.message)
        val f = file(ctx)
        val stream = f.startWrite()
        try { stream.write(data.toString().toByteArray(Charsets.UTF_8)); f.finishWrite(stream) }
        catch (e: Exception) { f.failWrite(stream); throw e }
    }

    private fun enqueue(ctx: Context, state: SummaryState, manual: Boolean = false) {
        if (!available || !state.enabled) return
        val now = System.currentTimeMillis()
        val delay = if (manual) 0L else (StudyDay().sendAt(state.day)-now).coerceAtLeast(0L)
        val req = OneTimeWorkRequestBuilder<SummaryWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("since" to state.since, "day" to state.day, "manual" to manual))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .addTag(TAG).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("$TAG-${state.since}-${state.day}",
            if (manual) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, req)
    }

    @Synchronized fun choose(ctx: Context, enable: Boolean) {
        check(!enable || available)
        val old = read(ctx)
        if (old.enabled == enable && old.decided) return
        if (!enable) {
            // Preserve this install's pseudonym locally across a user-requested re-enable.
            write(ctx, SummaryState(true, token = old.token))
            WorkManager.getInstance(ctx).cancelAllWorkByTag(TAG)
            return
        }
        val now = System.currentTimeMillis()
        val token = old.token.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
            ?: hex(ByteArray(32).also { SecureRandom().nextBytes(it) })
        val next = SummaryState(true, true, now, token, StudyDay().date(now), "等待首份汇总")
        write(ctx, next)
        enqueue(ctx,next)
    }

    @Synchronized fun manual(ctx: Context): Boolean {
        val s = read(ctx)
        if (!s.enabled || s.day >= StudyDay().date(System.currentTimeMillis())) return false
        // Same idempotency identity; a replacement arriving during an upload cannot create
        // a second row on the server, which upserts the token + day pair.
        enqueue(ctx,s,true)
        return true
    }

    @Synchronized fun current(ctx: Context, since: Long, day: String) =
        read(ctx).takeIf { it.enabled && it.since == since && it.day == day }

    @Synchronized fun complete(ctx: Context, s: SummaryState, ok: Boolean) {
        current(ctx,s.since,s.day) ?: return
        val cal = StudyDay()
        val whenDone = cal.stamp(System.currentTimeMillis())
        val next = if (ok) s.copy(day=cal.next(s.day),message="${s.day} 已同步 · $whenDone")
                   else s.copy(message="同步未成功 · $whenDone，将自动重试")
        write(ctx,next)
        if (ok) enqueue(ctx,next)
    }

    @Synchronized fun schedule(ctx: Context) { read(ctx).takeIf { it.enabled }?.let { enqueue(ctx,it) } }

    @Synchronized fun skipExpired(ctx:Context, s:SummaryState, day:String) {
        current(ctx,s.since,s.day) ?: return
        val next=s.copy(day=day, message="已跳过超过本机保留期限的日期")
        write(ctx,next)
        enqueue(ctx,next)
    }

    fun restore(app: WordDrillApp) {
        app.container.appScope.launch(Dispatchers.IO) {
            // This edition uses a separate package; no email account or legacy work.
            runCatching { schedule(app) }
        }
    }

    fun upload(s: SummaryState, data: JSONObject, active: () -> Boolean): Boolean {
        val url = URL(BuildConfig.SUMMARY_URL)
        check(url.protocol == "https" && url.userInfo == null && url.port in listOf(-1,443))
        val conn = url.openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.doOutput = true
            conn.setRequestProperty("Authorization","Bearer ${s.token}")
            conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
            conn.setRequestProperty("Accept","application/json")
            conn.setRequestProperty("User-Agent","DailySummary")
            // No cookies: URLConnection does not have an app-wide cookie handler in this app.
            conn.setRequestProperty("Cookie","")
            val bytes = data.toString().toByteArray(Charsets.UTF_8)
            conn.setFixedLengthStreamingMode(bytes.size)
            if (!active()) return false
            conn.outputStream.use { if (!active()) return false; it.write(bytes) }
            if (!active() || conn.responseCode !in 200..299) return false
            val reply = conn.inputStream.use {
                val buf = ByteArray(512)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val n = it.read(buf)
                    if (n < 0) break
                    if (out.size()+n > 4096) return false
                    out.write(buf,0,n)
                }
                JSONObject(out.toString("UTF-8"))
            }
            return reply.opt("ok") == true
        } finally { conn.disconnect() }
    }
}

class SummaryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val since = inputData.getLong("since",-1L)
        val day = inputData.getString("day") ?: return@withContext Result.failure()
        val s = DailySummary.current(ctx,since,day)
        if (s == null) { DailySummary.schedule(ctx); return@withContext Result.success() }
        val cal = StudyDay()
        val now = System.currentTimeMillis()
        val oldest = cal.date(now-88L*86400000L)
        if (day < oldest) {
            DailySummary.skipExpired(ctx,s,oldest)
            return@withContext Result.success()
        }
        if (day >= cal.date(now) || (!inputData.getBoolean("manual",false) && now<cal.sendAt(day)))
            return@withContext Result.retry()
        try {
            val db = (ctx as WordDrillApp).container.wordDb.readableDatabase
            val report = StudyReport.build(db,day,cal,s.since)
            val ok = DailySummary.upload(s,report) { !isStopped && DailySummary.current(ctx,since,day)!=null }
            if (isStopped) return@withContext Result.retry()
            DailySummary.complete(ctx,s,ok)
            if (ok) Result.success() else Result.retry()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            runCatching { DailySummary.complete(ctx,s,false) }
            Result.retry()
        }
    }
}
