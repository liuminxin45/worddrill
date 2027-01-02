package com.worddrill.app.daily

import android.database.sqlite.SQLiteDatabase
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Date keys are local calendar dates, never a fixed 24-hour offset from dispatch. */
internal class StudyDay(val zone: TimeZone = TimeZone.getDefault()) {
    private fun format(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = zone }
    fun date(ms: Long) = format("yyyy-MM-dd").format(Date(ms))
    fun stamp(ms: Long) = format("yyyy-MM-dd HH:mm:ss").format(Date(ms))
    private fun start(date: String): Calendar = Calendar.getInstance(zone, Locale.US).apply {
        time = requireNotNull(format("yyyy-MM-dd").parse(date))
    }
    fun yesterday(now: Long): String = date(start(date(now)).apply { add(Calendar.DAY_OF_MONTH, -1) }.timeInMillis)
    fun next(day: String): String = date(start(day).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis)
    fun sendAt(day: String): Long = start(next(day)).apply { set(Calendar.HOUR_OF_DAY, 3) }.timeInMillis
    fun bounds(day: String) = start(day).timeInMillis to start(next(day)).timeInMillis
}

internal object StudyReport {
    /** All practice on this installation, independent of optional sharing. */
    fun localYesterday(db: SQLiteDatabase, now: Long, cal: StudyDay = StudyDay()): String {
        val report = build(db, cal.yesterday(now), cal)
        val attempts = report.getInt("attempts")
        if (attempts == 0) return "昨日本机暂无记录"
        return "昨日本机 · $attempts 次 · 去重 ${report.getInt("unique_words")} 词"
    }

    fun build(db: SQLiteDatabase, day: String, cal: StudyDay, since: Long = 0L): org.json.JSONObject {
        val (start, end) = cal.bounds(day)
        return db.rawQuery(
            """SELECT COUNT(*),COUNT(DISTINCT word_id),COALESCE(SUM(CASE WHEN correct=1 THEN 1 ELSE 0 END),0),
                      COALESCE(SUM(CASE WHEN correct=0 AND elapsed_ms=10000 THEN 1 ELSE 0 END),0),
                      COALESCE(SUM(MAX(elapsed_ms,0)),0),COALESCE(SUM(round_completed),0)
               FROM practice_event WHERE at>=? AND at<?""",
            arrayOf(maxOf(start,since).toString(), end.toString())
        ).use { c ->
            check(c.moveToFirst())
            org.json.JSONObject().put("day",day).put("attempts",c.getInt(0))
                .put("unique_words",c.getInt(1)).put("correct",c.getInt(2))
                .put("timeouts",c.getInt(3)).put("duration_ms",c.getLong(4)).put("rounds",c.getInt(5))
        }
    }
}
