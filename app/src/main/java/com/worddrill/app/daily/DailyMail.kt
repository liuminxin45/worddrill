package com.worddrill.app.daily

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.worddrill.app.WordDrillApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

internal class MailSummary(val to: String = "", val message: String = "", val enabled: Boolean = false)

internal object DailyMail {
    private const val TAG = "study-report"
    private fun enqueue(context: Context, item: Delivery) {
        val delay = (StudyDay().sendAt(item.day) - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<StudyMailWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("generation" to item.generation, "day" to item.day))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "$TAG-${item.generation}-${item.day}", ExistingWorkPolicy.KEEP, request)
    }

    fun restore(app: WordDrillApp) {
        app.container.appScope.launch(Dispatchers.IO) {
            runCatching { synchronized(this@DailyMail) { MailVault.read(app)?.let { enqueue(app, it) } } }
        }
    }

    @Synchronized fun snapshot(context: Context): MailSummary {
        return try {
            val item = MailVault.read(context) ?: return MailSummary()
            val whenDue = StudyDay().let { it.stamp(it.sendAt(item.day)).take(16) }
            val note = if (item.uncertain.isBlank()) "" else "\n${item.uncertain} 回执不明，请核对收件箱，未自动重发。"
            MailSummary(item.account.to, "${item.status}\n计划发送 $whenDue$note", true)
        } catch (_: Exception) {
            MailSummary(message = "无法解密日报设置，请清除后重新配置。", enabled = true)
        }
    }

    @Synchronized fun enable(context: Context, account: MailAccount) {
        require(account.valid)
        check(MailVault.read(context) == null)
        val item = Delivery(account, UUID.randomUUID().toString(), StudyDay().date(System.currentTimeMillis()), "已开启，等待首份日报")
        MailVault.save(context, item)
        try { enqueue(context, item) } catch (e: Exception) {
            MailVault.clear(context)
            throw e
        }
    }

    @Synchronized fun disable(context: Context) {
        MailVault.clear(context)
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
    }

    @Synchronized fun current(context: Context, generation: String, day: String): Delivery? =
        MailVault.read(context)?.takeIf { it.generation == generation && it.day == day }

    @Synchronized fun update(context: Context, old: Delivery, next: Delivery) {
        check(current(context, old.generation, old.day) != null)
        MailVault.save(context, next)
        if (next.day != old.day) enqueue(context, next)
    }

    @Synchronized fun ensureScheduled(context: Context) {
        MailVault.read(context)?.let { enqueue(context, it) }
    }

    fun reason(e: Exception) = when {
        e is Rejected && e.smtpCode in listOf(530, 534, 535) -> "请核对 QQ 邮箱及 SMTP 授权码"
        e is Rejected -> "QQ 邮箱拒收（${e.smtpCode}），请检查收发账户"
        e is javax.net.ssl.SSLException -> "未能验证 QQ 安全连接"
        else -> "连接或发送未完成"
    }
}

/**
 * WorkManager persists the day key, not a static 24h timer. A delayed job still sends
 * the intended date then queues the next day, one report per day including zero study.
 */
class StudyMailWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try { deliver() } catch (e: CancellationException) { throw e } catch (_: Exception) { Result.retry() }
    }

    private fun deliver(): Result {
        val generation = inputData.getString("generation") ?: return Result.failure()
        val day = inputData.getString("day") ?: return Result.failure()
        val ctx = applicationContext
        val item = DailyMail.current(ctx, generation, day)
        if (item == null) {
            DailyMail.ensureScheduled(ctx)
            return Result.success()
        }
        val cal = StudyDay()
        val now = System.currentTimeMillis()
        if (now < cal.sendAt(day)) return Result.retry()
        val next = cal.next(day)
        fun markUncertain() = DailyMail.update(ctx, item, item.updated(
            day = next, uncertain = day, status = "未收到完整回执 · ${cal.stamp(System.currentTimeMillis())}"))
        // A crash between the final terminator and SMTP acceptance cannot be replayed safely.
        if (item.submitting) {
            markUncertain()
            return Result.success()
        }
        val db = (ctx as WordDrillApp).container.wordDb.readableDatabase
        val letter = StudyReport.build(db, day, cal)
        var committed = false
        try {
            check(!isStopped && DailyMail.current(ctx, generation, day) != null)
            QqSmtp.send(item.account, letter, "$generation-$day", checkActive = {
                check(!isStopped && DailyMail.current(ctx, generation, day) != null)
            }) {
                check(!isStopped)
                DailyMail.update(ctx, item, item.updated(submitting = true, status = "正在提交 $day 日报"))
                committed = true
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (DailyMail.current(ctx, generation, day) == null) return Result.success()
            if (committed && e !is Rejected) {
                markUncertain()
                return Result.success()
            }
            DailyMail.update(ctx, item, item.updated(status =
                "${cal.stamp(System.currentTimeMillis())} · ${DailyMail.reason(e)}，稍后自动重试"))
            return Result.retry()
        }
        DailyMail.update(ctx, item, item.updated(day = next,
            status = "$day 日报已提交 · ${cal.stamp(System.currentTimeMillis())}"))
        return Result.success()
    }
}
