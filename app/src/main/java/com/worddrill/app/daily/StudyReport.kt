package com.worddrill.app.daily

import android.database.sqlite.SQLiteDatabase
import android.os.Build
import com.worddrill.app.BuildConfig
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
    fun next(day: String): String = date(start(day).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis)
    fun sendAt(day: String): Long = start(next(day)).apply { set(Calendar.HOUR_OF_DAY, 3) }.timeInMillis
    fun bounds(day: String) = start(day).timeInMillis to start(next(day)).timeInMillis
}

internal class Letter(val subject: String, val summary: String, val day: String = "", val csv: String? = null)

internal object StudyReport {
    // Imported word lists are untrusted; quoting by itself does not neutralize spreadsheet formulas.
    internal fun cell(value: String): String {
        val text = value.replace(Regex("[\\p{Cc}\\p{Cf}]"), " ")
        val prefix = if ((text.trimStart().firstOrNull() ?: ' ') in listOf('=', '+', '-', '@', '＝', '＋', '－', '＠')) "'" else ""
        return "\"" + prefix + text.replace("\"", "\"\"") + "\""
    }

    fun build(db: SQLiteDatabase, day: String, cal: StudyDay): Letter {
        val (from, until) = cal.bounds(day)
        val csv = StringBuilder("\uFEFF作答时间,词库,词条,释义,模式,结果,耗时毫秒,词条编号,记录编号,所选答案,下次复习,累计遗忘次数,已刷轮次\r\n")
        val seen = HashSet<Long>()
        var count = 0
        var correct = 0
        var timeouts = 0
        var duration = 0L
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).apply { timeZone = cal.zone }
        db.rawQuery(
            """SELECT e.at,COALESCE(e.book_snapshot,b.name),COALESCE(e.word_snapshot,w.word),
                      COALESCE(e.meaning_snapshot,w.meaning),e.mode,e.correct,e.elapsed_ms,e.word_id,e._id,
                      e.response,e.next_due,e.lapse_count,e.rounds_after
               FROM practice_event e LEFT JOIN words w ON w._id=e.word_id
               LEFT JOIN books b ON b._id=w.book_id WHERE e.at>=? AND e.at<? ORDER BY e.at,e._id""",
            arrayOf(from.toString(), until.toString()),
        ).use { rows ->
            while (rows.moveToNext()) {
                val ok = rows.getInt(5) != 0
                val elapsed = rows.getLong(6)
                val timeout = !ok && elapsed == 10_000L
                val mode = when (val raw = rows.getString(4)) {
                    "FLASHCARD" -> "闪卡快刷"
                    "EN_ZH" -> "英译汉"
                    else -> raw
                }
                val result = when {
                    ok -> "正确"
                    timeout -> "超时"
                    else -> "错误或不认识"
                }
                count++
                if (ok) correct++
                if (timeout) timeouts++
                duration += elapsed
                seen.add(rows.getLong(7))
                csv.append(stamp.format(Date(rows.getLong(0)))).append(',')
                    .append(cell(rows.getString(1) ?: "已删除词库")).append(',')
                    .append(cell(rows.getString(2).orEmpty())).append(',')
                    .append(cell(rows.getString(3).orEmpty())).append(',')
                    .append(cell(mode)).append(',').append(result).append(',').append(elapsed)
                    .append(',').append(rows.getLong(7)).append(',').append(rows.getLong(8))
                    .append(',').append(cell(rows.getString(9).orEmpty()))
                    .append(',').append(if (rows.isNull(10)) "" else cal.stamp(rows.getLong(10)))
                    .append(',').append(rows.getString(11).orEmpty())
                    .append(',').append(rows.getString(12).orEmpty()).append("\r\n")
            }
        }
        val rate = if (count == 0) "暂无" else String.format(Locale.US, "%.1f%%", 100.0 * correct / count)
        val body = """
            $day 学习日报（${cal.zone.id}）
            刷词 $count 次，涉及 ${seen.size} 个词条，重复 ${count - seen.size} 次。
            正确 $correct 次，错误或不认识 ${count - correct - timeouts} 次，超时 $timeouts 次。正确率：$rate。
            累计作答 ${duration / 60000} 分 ${duration / 1000 % 60} 秒。

            附件为本机当天全部作答记录。不同词库的同一拼写按不同词条统计；词义、所选答案和复习计划均按作答当时记录。
            设备：${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）
            软件：速刷单词 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）
        """.trimIndent()
        return Letter("速刷单词 · $day 学习日报", body, day, csv.toString())
    }
}
