package com.worddrill.app.daily

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StudyReportTest {
    private val cal = StudyDay(TimeZone.getTimeZone("Asia/Shanghai"))

    @Test fun schedulesAtThreeAcrossNewYearAndDaylightSavings() {
        assertEquals("2027-01-01 03:00:00", cal.stamp(cal.sendAt("2026-12-31")))
        assertEquals("2028-02-29 03:00:00", cal.stamp(cal.sendAt("2028-02-28")))
        val la = StudyDay(TimeZone.getTimeZone("America/Los_Angeles"))
        val (start, end) = la.bounds("2026-03-08")
        assertEquals(23L, TimeUnit.MILLISECONDS.toHours(end - start))
        assertEquals("2026-03-08", la.yesterday(end))
        assertEquals("2026-03-08 03:00:00", la.stamp(la.sendAt("2026-03-07")))
    }

    @Test fun summaryContainsOnlyConsentBoundAggregateIncludingRepeatsAndRoundCompletions() {
        SQLiteDatabase.create(null).use { db ->
            db.execSQL("CREATE TABLE practice_event(_id INTEGER PRIMARY KEY,word_id INTEGER,at INTEGER,correct INTEGER,elapsed_ms INTEGER,round_completed INTEGER,word_snapshot TEXT)")
            val (from, until) = cal.bounds("2026-12-31")
            db.execSQL("INSERT INTO practice_event VALUES(1,3,${from - 1},1,50,1,'private')")
            db.execSQL("INSERT INTO practice_event VALUES(2,3,$from,1,1600,0,'private')")
            db.execSQL("INSERT INTO practice_event VALUES(3,3,${from+1},0,10000,0,'private')")
            db.execSQL("INSERT INTO practice_event VALUES(4,5,${until-1},0,3000,1,'private')")
            db.execSQL("INSERT INTO practice_event VALUES(5,3,$until,1,50,1,'private')")
            val summary = StudyReport.build(db,"2026-12-31",cal)
            assertEquals(setOf("day","attempts","unique_words","correct","timeouts","duration_ms","rounds"),summary.keys().asSequence().toSet())
            assertEquals("2026-12-31",summary.getString("day"))
            assertEquals(3,summary.getInt("attempts"))
            assertEquals(2,summary.getInt("unique_words"))
            assertEquals(1,summary.getInt("correct"))
            assertEquals(1,summary.getInt("timeouts"))
            assertEquals(14600L,summary.getLong("duration_ms"))
            assertEquals(1,summary.getInt("rounds"))
            assertFalse(summary.toString().contains("private"))
            assertEquals("昨日本机 · 3 次 · 去重 2 词", StudyReport.localYesterday(db, until, cal))
            assertEquals("昨日本机暂无记录", StudyReport.localYesterday(db, cal.bounds("2026-12-29").first, cal))
            val after = StudyReport.build(db,"2026-12-31",cal,from+1)
            assertEquals(2,after.getInt("attempts"))
            assertEquals(0,after.getInt("correct"))
            assertEquals(1,after.getInt("rounds"))
            assertEquals(0,StudyReport.build(db,"2026-12-28",cal).getInt("attempts"))
        }
    }

    @Test fun displayedPseudonymIsHashPrefixNotToken() {
        val token = "a".repeat(64)
        val expected = java.security.MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }.take(8)
        assertEquals(expected,SummaryState(enabled=true,token=token).pseudonym)
        assertEquals("",SummaryState(enabled=false,token=token).pseudonym)
    }
}
